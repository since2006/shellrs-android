#!/usr/bin/env python3
"""A model service for trying AI 助手 by hand, without a key or a network:
it speaks OpenAI's Chat Completions (streamed) and lists two models, so a
model service of the type OpenAI at its address refreshes, tests and talks.

  scripts/fake-model.py [port]   127.0.0.1, port 11435 unless given

The emulator reaches it at http://10.0.2.2:<port>/v1. It answers by the last
message, so each tool can be tried:

  terminal  read_terminal              disk  run_command `df -h`
  rm        run_command (dangerous)    slow  run_command `sleep 30` (to stop)
  file      read_file /etc/os-release  long  an answer some screens long
  else      some Markdown: a list, a link, code

A tool's answer is shown back in a code block. Every answer says it took
1200 input and 80 output tokens.
"""
import json
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


def chunk(delta, finish=None):
    choice = {"index": 0, "delta": delta}
    if finish:
        choice["finish_reason"] = finish
    return {"choices": [choice]}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        sys.stderr.write("%s %s\n" % (self.command, self.path))

    def do_GET(self):
        if not self.path.endswith("/models"):
            self.send_error(404)
            return
        body = json.dumps({"data": [{"id": "fake-chat"}, {"id": "fake-reasoner"}]}).encode()
        self.send_response(200)
        self.send_header("content-type", "application/json")
        self.send_header("content-length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        length = int(self.headers.get("content-length", 0))
        request = json.loads(self.rfile.read(length) or b"{}")
        messages = request.get("messages", [])
        last = messages[-1] if messages else {}
        self.send_response(200)
        self.send_header("content-type", "text/event-stream")
        self.end_headers()

        def send(event):
            self.wfile.write(("data: %s\n\n" % json.dumps(event)).encode())
            self.wfile.flush()

        def text(words, piece=6):
            # In pieces, a little apart, as a model streams.
            for i in range(0, len(words), piece):
                send(chunk({"content": words[i:i + piece]}))
                time.sleep(0.03)
            send(chunk({}, "stop"))

        def call(name, arguments):
            send(chunk({"tool_calls": [{"index": 0, "id": "call_%d" % time.time_ns(), "type": "function",
                                         "function": {"name": name, "arguments": json.dumps(arguments)}}]}))
            send(chunk({}, "tool_calls"))

        if last.get("role") == "tool":
            output = str(last.get("content", ""))
            text("I looked. Here is what came back:\n\n```\n%s\n```\n\nAll done." % output[:600])
        else:
            content = last.get("content", "")
            if isinstance(content, list):
                content = " ".join(part.get("text", "") for part in content if isinstance(part, dict))
            words = content.lower()
            if "long" in words:
                text("".join("## Part %d\n\nA paragraph about part %d, long enough to wrap on a phone's "
                             "screen at least once or twice.\n\n- one point\n- another point\n\n"
                             "```sh\necho part-%d\n```\n\n" % (n, n, n) for n in range(1, 21))
                     + "The end of the long answer.", piece=40)
            elif "terminal" in words:
                call("read_terminal", {"lines": 50})
            elif "disk" in words:
                call("run_command", {"command": "df -h"})
            elif "rm" in words:
                call("run_command", {"command": "rm -rf /tmp/shellrs-fake"})
            elif "slow" in words:
                call("run_command", {"command": "sleep 30; echo woke", "timeout": 120})
            elif "file" in words:
                call("read_file", {"path": "/etc/os-release"})
            else:
                text("You said **%s**.\n\n- a list item\n- [a link](https://shellrs.com)\n\n"
                     "`inline code` and:\n\n```sh\nuname -a\n```" % content[-200:])
        send({"choices": [], "usage": {"prompt_tokens": 1200, "completion_tokens": 80}})
        self.wfile.write(b"data: [DONE]\n\n")
        self.wfile.flush()


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 11435
    ThreadingHTTPServer(("127.0.0.1", port), Handler).serve_forever()
