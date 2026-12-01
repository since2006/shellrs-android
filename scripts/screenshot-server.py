#!/usr/bin/env python3
"""SSH servers for the README's screenshots, on 127.0.0.1 (the emulator reaches
them at 10.0.2.2): one port per host, from 2301, each a made-up server as
Status reads it (its system, and readings that move as a real one's do), whose
terminal and files are a real Ubuntu container's. A SOCKS5 proxy on 2300 takes
each host's name (api.example, db.example, …) on port 22 to its port, so the
hosts can be saved by name, through the proxy at 10.0.2.2:2300.

  root=$(mktemp -d)                 # the container's /srv, shared with SFTP
  docker run -d --rm --name shellrs-demo --hostname api-prod \\
    -v "$root/srv:/srv" ubuntu:24.04 sleep infinity
  docker exec shellrs-demo sh -c 'apt-get update -qq && apt-get install -y -qq git >/dev/null &&
    useradd -m -s /bin/bash deploy && chown deploy /srv'
  docker exec -i -u deploy shellrs-demo bash < scripts/screenshot-project.sh
  python3 -m venv venv && venv/bin/pip install asyncssh
  venv/bin/python scripts/screenshot-server.py "$root"

Any user logs in with no password (a host's login 「无需密码」). An exec request
that is Status's reading (it has `@@stat`) gets the port's made-up reading; the
core's system probe gets the port's /etc/os-release; any other command, and the
terminal, run in the container as `deploy` in /srv/apps/api. SFTP serves
<root>, so the files are the terminal's. Every host has the same key, kept in
<root>/.host_key and printed on start, for the app's known_hosts.

For AI 助手, a model service at http://10.0.2.2:2399/v1 (the type OpenAI, any
key, the model deepseek-chat) has one conversation, whatever is asked: it runs
two commands on the host and answers about the payment webhooks, in Chinese
when the question is.
"""
import asyncio
import fcntl
import http.server
import json
import os
import pty
import random
import signal
import socket
import struct
import subprocess
import sys
import termios
import threading
import time

import asyncssh

CONTAINER = "shellrs-demo"
START = time.time()

# port, the name it is reached by through the proxy, hostname, os-release ID, PRETTY_NAME, cores, memory GiB, CPU %, memory %,
# disk GiB, disk %, received and sent bytes/s, load, days up
HOSTS = [
    (2301, "api.example", "api-prod-1", "ubuntu", "Ubuntu 24.04.1 LTS", 8, 16, 31, 56, 160, 46, 1.8e6, 3.4e6, 2.47, 14),
    (2302, "staging.example", "web-stage", "debian", "Debian GNU/Linux 12 (bookworm)", 4, 8, 7, 41, 80, 34, 1.0e5, 1.05e5, 0.18, 3),
    (2303, "db.example", "db-prod", "ubuntu", "Ubuntu 22.04.5 LTS", 16, 64, 40, 88, 1000, 71, 5.66e5, 1.26e7, 5.80, 87),
    (2304, "monitor.example", "monitoring", "centos", "CentOS Stream 9", 4, 8, 26, 71, 200, 66, 6.46e5, 3.87e5, 1.19, 27),
    (2305, "api2.example", "api-prod-2", "ubuntu", "Ubuntu 24.04.1 LTS", 8, 16, 25, 52, 160, 44, 2.1e6, 2.8e6, 1.96, 41),
    (2306, "dev.example", "dev", "alpine", "Alpine Linux v3.21", 4, 8, 17, 45, 120, 63, 3.86e5, 4.33e5, 2.73, 6),
    (2307, "redis.example", "redis-prod", "debian", "Debian GNU/Linux 12 (bookworm)", 4, 16, 14, 67, 80, 29, 1.2e6, 6.8e6, 0.44, 87),
    (2308, "backup.example", "backup", "opensuse-leap", "openSUSE Leap 15.6", 4, 8, 6, 36, 2000, 78, 3.3e6, 2.41e5, 0.26, 118),
    (2309, "web.example", "web-prod", "rocky", "Rocky Linux 9.5 (Blue Onyx)", 8, 16, 25, 50, 160, 58, 2.6e6, 2.2e6, 0.94, 32),
    (2310, "mq.example", "queue-prod", "rocky", "Rocky Linux 9.5 (Blue Onyx)", 4, 8, 20, 57, 80, 37, 1.2e6, 3.3e6, 0.56, 63),
    (2311, "edge.example", "gateway", "alpine", "Alpine Linux v3.21", 2, 4, 13, 45, 40, 21, 3.8e6, 1.04e7, 0.32, 152),
    (2312, "worker.example", "workers", "ubuntu", "Ubuntu 24.04.1 LTS", 16, 32, 55, 64, 320, 52, 3.86e5, 5.17e5, 8.01, 9),
]


def wobble(value, spread):
    """[value], a little different each time: a real server's numbers move."""
    return value * (1 + random.uniform(-spread, spread))


class Host:
    def __init__(self, entry):
        (self.port, self.address, self.name, self.id, self.pretty, self.cores, self.memory, self.cpu, self.used,
         self.disk, self.full, self.rx, self.tx, self.load, self.days) = entry
        self.last = time.time() - 2
        self.ticks = [[200000.0, 0, 80000.0, 3000000.0, 4000.0, 0, 2000.0, 0] for _ in range(self.cores)]
        self.received = 9.1e10
        self.sent = 7.4e10
        self.io = 4.0e6

    def probe(self):
        return f'Linux\nNAME="{self.pretty}"\nID={self.id}\nPRETTY_NAME="{self.pretty}"\n'

    def reading(self, command):
        now = time.time()
        elapsed = max(now - self.last, 0.5)
        self.last = now
        lines = []
        if "@@host" in command:
            lines += ["@@host", self.name, "@@arch", "x86_64", "@@os", self.pretty, "@@kernel", "6.8.0-49-generic",
                      "@@cpu", "model name\t: Intel(R) Xeon(R) Gold 6338 CPU @ 2.00GHz", "@@page", "4096"]
        up = self.days * 86400 + 5 * 3600 + (now - START)
        lines += ["@@uptime", f"{up:.2f} {up * self.cores * 0.7:.2f}"]
        load = wobble(self.load, 0.05)
        lines += ["@@loadavg", f"{load:.2f} {self.load * 0.92:.2f} {self.load * 0.85:.2f} 3/{280 + self.cores * 25} 48213"]
        # USER_HZ ticks: each core busy for about the host's CPU, user time three quarters of it.
        lines.append("@@stat")
        total = [0.0] * 8
        cores = []
        for index, ticks in enumerate(self.ticks):
            busy = min(max(wobble(self.cpu / 100, 0.3), 0.01), 0.98) * elapsed * 100
            ticks[0] += busy * 0.75
            ticks[2] += busy * 0.25
            ticks[3] += elapsed * 100 - busy
            cores.append(f"cpu{index} " + " ".join(str(int(t)) for t in ticks))
            total = [a + b for a, b in zip(total, ticks)]
        lines.append("cpu  " + " ".join(str(int(t)) for t in total))
        lines += cores
        kib = self.memory * 1024 * 1024
        available = int(kib * (1 - wobble(self.used, 0.01) / 100))
        lines += ["@@memory", f"MemTotal:       {kib} kB", f"MemFree:        {available // 3} kB",
                  f"MemAvailable:   {available} kB", f"Buffers:        {kib // 40} kB", f"Cached:         {kib // 5} kB",
                  f"SwapTotal:      {kib // 4} kB", f"SwapFree:       {kib // 4 - kib // 60} kB"]
        self.received += wobble(self.rx, 0.15) * elapsed
        self.sent += wobble(self.tx, 0.15) * elapsed
        lines += ["@@net", "Inter-|   Receive                                                |  Transmit",
                  " face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed",
                  "    lo: 81234567 412345 0 0 0 0 0 0 81234567 412345 0 0 0 0 0 0",
                  f"  eth0: {int(self.received)} 91234567 0 0 0 0 0 0 {int(self.sent)} 81234567 0 0 0 0 0 0"]
        lines += ["@@route", "Iface\tDestination\tGateway \tFlags\tRefCnt\tUse\tMetric\tMask\t\tMTU\tWindow\tIRTT",
                  "eth0\t00000000\t0101A8C0\t0003\t0\t0\t100\t00000000\t0\t0\t0"]
        self.io += elapsed * 1000 * min(self.cpu / 100 + 0.05, 0.9)
        lines += ["@@diskstats", f"   8       0 sda 812345 1234 61234567 412345 923456 5678 81234567 612345 0 {int(self.io)} 1024690"]
        if "@@df" in command:
            size = self.disk * 1024 * 1024
            used = int(size * self.full / 100)
            lines += ["@@df", "Filesystem     1024-blocks      Used Available Capacity Mounted on",
                      f"/dev/sda1      {size} {used} {size - used} {self.full}% /"]
        if "@@processes" in command:
            lines += ["@@snmp", "Tcp: 1 200 120000 -1 812345 912345 1234 2345 48 9123456789 8123456789 1234 0 4567 0",
                      "@@sockstat", "TCP: inuse 48 orphan 0 tw 12 alloc 52 mem 6", "@@users", "0 root", "1000 deploy",
                      "@@processes"]
            for pid, name, cpu in [(1123, "node", 812345), (1188, "postgres", 412345), (2201, "nginx", 212345), (1, "systemd", 9123)]:
                lines.append(f"1000 {pid} ({name}) S 1 {pid} {pid} 0 -1 4194560 0 0 0 0 {cpu} {cpu // 4} 0 0 20 0 8 0 1000 912345678 51234")
        return "\n".join(lines) + "\n"


class Server(asyncssh.SSHServer):
    def begin_auth(self, username):
        # No password, as the hosts' login says.
        return False


def container(*arguments, tty=False):
    return ["docker", "exec", "-i"] + (["-t"] if tty else []) + [
        "-u", "deploy", "-w", "/srv/apps/api", "-e", "TERM=xterm-256color", CONTAINER, *arguments]


def handler(host):
    async def handle(process):
        command = process.command
        if command and "@@stat" in command:
            process.stdout.write(host.reading(command).encode())
            process.exit(0)
        elif command and command.startswith("uname -s; cat /etc/os-release"):
            process.stdout.write(host.probe().encode())
            process.exit(0)
        elif command:
            done = subprocess.run(container("bash", "-lc", command), capture_output=True)
            process.stdout.write(done.stdout)
            process.stderr.write(done.stderr)
            process.exit(done.returncode)
        else:
            await terminal(process)

    return handle


async def terminal(process):
    """A login shell in the container, on a pseudo-terminal of the right size."""
    master, slave = pty.openpty()

    def resize(size):
        width, height, pixel_width, pixel_height = size
        fcntl.ioctl(master, termios.TIOCSWINSZ, struct.pack("HHHH", height, width, pixel_width, pixel_height))

    resize(process.term_size)
    child = subprocess.Popen(container("bash", "-l", tty=True), stdin=slave, stdout=slave, stderr=slave,
                             start_new_session=True)
    os.close(slave)
    loop = asyncio.get_running_loop()

    def read():
        try:
            data = os.read(master, 65536)
        except OSError:
            data = b""
        if data:
            process.stdout.write(data)
        else:
            loop.remove_reader(master)
            process.exit(0)

    loop.add_reader(master, read)
    try:
        while True:
            try:
                data = await process.stdin.read(65536)
                if not data:
                    break
                os.write(master, data)
            except asyncssh.TerminalSizeChanged as change:
                resize(change.term_size)
    finally:
        loop.remove_reader(master)
        os.close(master)
        try:
            os.killpg(child.pid, signal.SIGTERM)
        except ProcessLookupError:
            pass


PROXY = 2300
SOCKS_VERSION = 5
MODEL = 2399

# AI 助手's conversation: a question about the payment webhooks, two commands on the
# host, then the answer. English, or Chinese when the question is.
CALLS = [
    "grep -c 'webhook.*failed' logs/api-*.log",
    "grep 'on retry' logs/api-2026-11-30.log | tail -n 3",
]
ANSWERS = {
    "en": """**No, they stopped with 2.8.1.** It went out on Nov 28 at 18:03 (`v2.8.1`):

- **Nov 27–28**, before it: 17 and 9 deliveries failed.
- **Nov 29–30**: none failed. The ones that got a `502` from billing went through on the retry 2.8.1 added.

So billing still answers 502 now and then; 2.8.1 only rides it out. To watch the retries as they happen:

```sh
tail -f logs/*.log | grep retry
```""",
    "zh": """**没有了，2.8.1 上线后就不再失败。** 它是 11 月 28 日 18:03 上线的（`v2.8.1`）：

- **11 月 27、28 日**，上线前：分别失败 17 次和 9 次。
- **11 月 29、30 日**：一次都没失败。billing 返回 `502` 的那些，靠 2.8.1 加的重试第二次送达了。

也就是说 billing 还是会偶尔返回 502，只是 2.8.1 扛住了。想实时看重试：

```sh
tail -f logs/*.log | grep retry
```""",
}


class Model(http.server.BaseHTTPRequestHandler):
    """OpenAI's Chat Completions, streamed: the conversation above, whatever is asked."""

    def log_message(self, *args):
        pass

    def do_GET(self):
        body = json.dumps({"data": [{"id": "deepseek-chat"}]}).encode()
        self.send_response(200 if self.path.endswith("/models") else 404)
        self.send_header("content-type", "application/json")
        self.send_header("content-length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        request = json.loads(self.rfile.read(int(self.headers.get("content-length", 0))) or b"{}")
        messages = request.get("messages", [])
        asked = next((m for m in reversed(messages) if m.get("role") == "user"), {}).get("content", "")
        if isinstance(asked, list):
            asked = " ".join(part.get("text", "") for part in asked if isinstance(part, dict))
        language = "zh" if any("一" <= c <= "鿿" for c in asked) else "en"
        answered = 0
        for message in reversed(messages):
            if message.get("role") == "user":
                break
            answered += message.get("role") == "tool"
        self.send_response(200)
        self.send_header("content-type", "text/event-stream")
        self.end_headers()

        def send(delta, finish=None):
            choice = {"index": 0, "delta": delta}
            if finish:
                choice["finish_reason"] = finish
            self.wfile.write(f"data: {json.dumps({'choices': [choice]})}\n\n".encode())
            self.wfile.flush()

        if not request.get("tools"):
            send({"content": "OK"}, "stop")
        elif answered < len(CALLS):
            time.sleep(0.6)
            arguments = json.dumps({"command": CALLS[answered]})
            send({"tool_calls": [{"index": 0, "id": f"call_{answered}", "type": "function",
                                  "function": {"name": "run_command", "arguments": arguments}}]}, "tool_calls")
        else:
            answer = ANSWERS[language]
            for start in range(0, len(answer), 12):
                send({"content": answer[start:start + 12]})
                time.sleep(0.02)
            send({}, "stop")
        usage = {"prompt_tokens": 2400 + 600 * answered, "completion_tokens": 60 if answered < len(CALLS) else 180}
        self.wfile.write(f"data: {json.dumps({'choices': [], 'usage': usage})}\n\n".encode())
        self.wfile.write(b"data: [DONE]\n\n")
        self.wfile.flush()


async def pipe(reader, writer):
    try:
        while data := await reader.read(65536):
            writer.write(data)
            await writer.drain()
        writer.write_eof()
    except (ConnectionError, OSError):
        writer.close()


async def proxy(reader, writer):
    """SOCKS5, no password: a host's name on port 22 is that host's port here."""
    ports = {entry[1]: entry[0] for entry in HOSTS}
    try:
        _, methods = await reader.readexactly(2)
        await reader.readexactly(methods)
        writer.write(bytes([SOCKS_VERSION, 0]))
        _, command, _, kind = await reader.readexactly(4)
        if kind == 3:
            name = (await reader.readexactly((await reader.readexactly(1))[0])).decode()
        else:
            name = socket.inet_ntop(socket.AF_INET if kind == 1 else socket.AF_INET6,
                                    await reader.readexactly(4 if kind == 1 else 16))
        port = int.from_bytes(await reader.readexactly(2), "big")
        if command != 1 or port != 22 or name not in ports:
            # 4: host unreachable.
            writer.write(bytes([SOCKS_VERSION, 4, 0, 1]) + bytes(6))
            await writer.drain()
            writer.close()
            return
        host_reader, host_writer = await asyncio.open_connection("127.0.0.1", ports[name])
        writer.write(bytes([SOCKS_VERSION, 0, 0, 1]) + bytes(6))
        await writer.drain()
        await asyncio.gather(pipe(reader, host_writer), pipe(host_reader, writer))
    except (asyncio.IncompleteReadError, ConnectionError, OSError):
        writer.close()


def host_key(root):
    """One key for every host, kept in <root>, so a restarted server is the same host."""
    path = os.path.join(root, ".host_key")
    if not os.path.exists(path):
        asyncssh.generate_private_key("ssh-ed25519").write_private_key(path)
    return asyncssh.read_private_key(path)


async def main(root):
    key = host_key(root)
    print(key.export_public_key().decode().strip(), flush=True)
    await asyncio.start_server(proxy, "127.0.0.1", PROXY)
    model = http.server.ThreadingHTTPServer(("127.0.0.1", MODEL), Model)
    threading.Thread(target=model.serve_forever, daemon=True).start()
    for entry in HOSTS:
        host = Host(entry)
        await asyncssh.create_server(
            Server, "127.0.0.1", host.port, server_host_keys=[key], encoding=None,
            process_factory=handler(host), line_editor=False,
            sftp_factory=lambda channel: asyncssh.SFTPServer(channel, chroot=root),
        )
    print(f"{len(HOSTS)} hosts on 127.0.0.1:{HOSTS[0][0]}-{HOSTS[-1][0]}, SOCKS5 on {PROXY}, "
          f"a model service on http://127.0.0.1:{MODEL}/v1", flush=True)
    await asyncio.Event().wait()


if __name__ == "__main__":
    asyncio.run(main(os.path.abspath(sys.argv[1])))
