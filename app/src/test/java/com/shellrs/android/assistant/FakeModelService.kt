package com.shellrs.android.assistant

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * A model service on this computer speaking OpenAI's Chat Completions, answering each request with
 * the next answer pushed, as the core's scripted transport does: no test talks to a real one. It
 * keeps the requests, for the tests to read what was sent.
 */
class FakeModelService : AutoCloseable {
    data class Request(val method: String, val path: String, val headers: Map<String, String>, val body: String) {
        val json: JsonObject
            get() = Json.parseToJsonElement(body).jsonObject

        /** Everything the conversation's messages say, as one text, for a test to look for what went. */
        val sent: String
            get() = json["messages"].toString()
    }

    sealed interface Answer {
        /** An event stream, its `data:` lines in order. */
        data class Stream(val events: List<String>) : Answer

        data class Plain(val status: Int, val body: String) : Answer

        /** Holds the request until [release], as a slow model does. */
        class Hang(val release: CountDownLatch = CountDownLatch(1)) : Answer

        /** An event stream that stops after [first] until [release], then goes on with [rest]. */
        class Paused(val first: List<String>, val rest: List<String>, val release: CountDownLatch) : Answer
    }

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val answers = LinkedBlockingQueue<Answer>()
    private val hanging = CopyOnWriteArrayList<CountDownLatch>()
    val requests = CopyOnWriteArrayList<Request>()

    /** The address a model service record has: the protocol's path goes after its `/v1`. */
    val baseUrl: String
        get() = "http://127.0.0.1:${server.address.port}/v1"

    init {
        server.createContext("/") { exchange -> answer(exchange) }
        server.executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        server.start()
    }

    fun push(answer: Answer) {
        answers += answer
    }

    /** The answer to a chat: [text] streamed in pieces, then its usage. */
    fun text(text: String, input: Int = 50, output: Int = 10) = push(
        Answer.Stream(
            text.chunked(4).map { piece -> chunk(buildJsonObject { put("content", piece) }) } +
                chunk(buildJsonObject {}, finish = "stop") +
                usage(input, output),
        ),
    )

    /** The answer to a chat streamed in two parts, the second once [release] is let go. */
    fun textHeld(first: String, rest: String, release: CountDownLatch) = push(
        Answer.Paused(
            first.chunked(4).map { piece -> chunk(buildJsonObject { put("content", piece) }) },
            rest.chunked(4).map { piece -> chunk(buildJsonObject { put("content", piece) }) } +
                chunk(buildJsonObject {}, finish = "stop") +
                usage(50, 10),
            release,
        ),
    )

    /** The answer that calls the tool [name] with [input], as JSON. */
    fun tool(id: String, name: String, input: JsonObject) = push(
        Answer.Stream(
            listOf(
                chunk(buildJsonObject {
                    putJsonArray("tool_calls") {
                        add(buildJsonObject {
                            put("index", 0)
                            put("id", id)
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", name)
                                put("arguments", "")
                            }
                        })
                    }
                }),
                chunk(buildJsonObject {
                    putJsonArray("tool_calls") {
                        add(buildJsonObject {
                            put("index", 0)
                            putJsonObject("function") { put("arguments", input.toString()) }
                        })
                    }
                }),
                chunk(buildJsonObject {}, finish = "tool_calls"),
                usage(40, 8),
            ),
        ),
    )

    /** `GET /v1/models`, as the services list them. */
    fun models(vararg ids: String) = push(
        Answer.Plain(
            200,
            buildJsonObject {
                put("object", "list")
                put("data", JsonArray(ids.map { id -> buildJsonObject { put("id", id) } }))
            }.toString(),
        ),
    )

    /** A failure, as the services send them. */
    fun error(status: Int, type: String, message: String) = push(
        Answer.Plain(
            status,
            buildJsonObject {
                putJsonObject("error") {
                    put("type", type)
                    put("message", message)
                }
            }.toString(),
        ),
    )

    /** Lets every request held go, with nothing more said. */
    fun releaseAll() {
        hanging.forEach { it.countDown() }
    }

    override fun close() {
        releaseAll()
        server.stop(0)
    }

    private fun answer(exchange: HttpExchange) {
        exchange.use {
            val body = exchange.requestBody.readBytes().decodeToString()
            val headers = exchange.requestHeaders.entries.associate { (name, values) -> name.lowercase() to values.joinToString(",") }
            requests += Request(exchange.requestMethod, exchange.requestURI.toString(), headers, body)
            when (val answer = answers.poll(10, TimeUnit.SECONDS) ?: Answer.Plain(500, "{\"error\":{\"message\":\"nothing scripted\"}}")) {
                is Answer.Stream -> {
                    exchange.responseHeaders.add("content-type", "text/event-stream")
                    exchange.sendResponseHeaders(200, 0)
                    exchange.responseBody.use { out ->
                        for (event in answer.events) {
                            out.write("data: $event\n\n".encodeToByteArray())
                            out.flush()
                        }
                        out.write("data: [DONE]\n\n".encodeToByteArray())
                    }
                }
                is Answer.Plain -> {
                    val bytes = answer.body.encodeToByteArray()
                    exchange.responseHeaders.add("content-type", "application/json")
                    exchange.sendResponseHeaders(answer.status, bytes.size.toLong())
                    exchange.responseBody.use { it.write(bytes) }
                }
                is Answer.Paused -> {
                    hanging += answer.release
                    exchange.responseHeaders.add("content-type", "text/event-stream")
                    exchange.sendResponseHeaders(200, 0)
                    exchange.responseBody.use { out ->
                        for (event in answer.first) {
                            out.write("data: $event\n\n".encodeToByteArray())
                            out.flush()
                        }
                        answer.release.await(60, TimeUnit.SECONDS)
                        for (event in answer.rest) {
                            out.write("data: $event\n\n".encodeToByteArray())
                            out.flush()
                        }
                        out.write("data: [DONE]\n\n".encodeToByteArray())
                    }
                }
                is Answer.Hang -> {
                    hanging += answer.release
                    exchange.responseHeaders.add("content-type", "text/event-stream")
                    exchange.sendResponseHeaders(200, 0)
                    answer.release.await(60, TimeUnit.SECONDS)
                }
            }
        }
    }

    private fun chunk(delta: JsonObject, finish: String? = null): String = buildJsonObject {
        put(
            "choices",
            buildJsonArray {
                add(buildJsonObject {
                    put("index", 0)
                    put("delta", delta)
                    if (finish != null) {
                        put("finish_reason", finish)
                    }
                })
            },
        )
    }.toString()

    private fun usage(input: Int, output: Int): String = buildJsonObject {
        put("choices", JsonArray(emptyList()))
        putJsonObject("usage") {
            put("prompt_tokens", input)
            put("completion_tokens", output)
        }
    }.toString()
}

/** A JSON object of strings and numbers, for a tool call's input. */
fun input(vararg pairs: Pair<String, Any>): JsonObject = JsonObject(
    pairs.associate { (key, value) ->
        key to (if (value is Number) JsonPrimitive(value) else JsonPrimitive(value.toString())) as JsonElement
    },
)
