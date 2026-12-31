"""Exercise a checksum-verified sing-box binary without root or external traffic.

The original TPROXY config is checked first. For the live test only, its
listeners become SOCKS on loopback. Fake upstreams implement CONNECT and
synthetic TCP DNS; they never connect to the requested destination.
"""
import copy
import ipaddress
import json
import pathlib
import socket
import socketserver
import struct
import subprocess
import sys
import tempfile
import threading
import time
from contextlib import contextmanager

from test_unified_root_config import generated, module


def exact(sock, size):
    data = b""
    while len(data) < size:
        chunk = sock.recv(size - len(data))
        if not chunk:
            raise EOFError("unexpected EOF")
        data += chunk
    return data


def read_address(sock, atyp):
    if atyp == 1:
        return str(ipaddress.IPv4Address(exact(sock, 4)))
    if atyp == 3:
        return exact(sock, exact(sock, 1)[0]).decode("ascii")
    if atyp == 4:
        return str(ipaddress.IPv6Address(exact(sock, 16)))
    raise AssertionError("unsupported address type")


def dns_answer(query, address):
    # Test queries contain one uncompressed A question.
    n = 12
    while query[n]:
        n += query[n] + 1
    question = query[12:n + 5]
    header = query[:2] + struct.pack("!HHHHH", 0x8180, 1, 1, 0, 0)
    return header + question + b"\xc0\x0c" + struct.pack("!HHIH", 1, 1, 60, 4) + bytes(ipaddress.IPv4Address(address).packed)


class ProxyHandler(socketserver.BaseRequestHandler):
    def handle(self):
        s = self.request
        s.settimeout(6)
        try:
            version, count = exact(s, 2)
            assert version == 5
            methods = exact(s, count)
            if 2 in methods:
                s.sendall(b"\x05\x02")
                assert exact(s, 1) == b"\x01"
                exact(s, exact(s, 1)[0])
                exact(s, exact(s, 1)[0])
                s.sendall(b"\x01\x00")
            elif 0 in methods:
                s.sendall(b"\x05\x00")
            else:
                raise AssertionError("mock SOCKS authentication")
            ver, cmd, reserved, atyp = exact(s, 4)
            assert (ver, cmd, reserved) == (5, 1, 0)
            dest = read_address(s, atyp)
            port = struct.unpack("!H", exact(s, 2))[0]
            self.server.requests.append((dest, port))
            s.sendall(b"\x05\x00\x00\x01\x00\x00\x00\x00\x00\x00")
            if port == 53:
                while True:
                    query = exact(s, struct.unpack("!H", exact(s, 2))[0])
                    self.server.queries.append(query[12:])
                    answer = dns_answer(query, self.server.answer)
                    s.sendall(struct.pack("!H", len(answer)) + answer)
            else:
                if exact(s, 4) == b"TEST":
                    s.sendall(self.server.marker)
        except (EOFError, OSError):
            return


class Proxy(socketserver.ThreadingTCPServer):
    daemon_threads = True
    allow_reuse_address = True


@contextmanager
def upstream(marker, answer):
    with Proxy(("127.0.0.1", 0), ProxyHandler) as server:
        server.marker, server.answer, server.requests, server.queries = marker, answer, [], []
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            yield server
        finally:
            server.shutdown()
            thread.join(3)


def free_ports(count):
    sockets = [socket.socket() for _ in range(count)]
    try:
        for sock in sockets:
            sock.bind(("127.0.0.1", 0))
        return [sock.getsockname()[1] for sock in sockets]
    finally:
        for sock in sockets:
            sock.close()


def candidate(ports, proxies):
    configs = []
    for port, proxy in zip(ports, proxies):
        config = generated(port, host="127.0.0.1")
        config["outbounds"][0]["server_port"] = proxy.server_address[1]
        config["dns"]["servers"] = [{"type": "tcp", "tag": "remote-dns",
                                      "server": "192.0.2.53", "server_port": 53,
                                      "detour": "proxy"}]
        configs.append(config)
    return module.compose(configs)


def write_config(directory, name, config):
    path = pathlib.Path(directory) / (name + ".json")
    path.write_text(json.dumps(config))
    return path


def check(binary, path, expected=True):
    run = subprocess.run([binary, "check", "-c", str(path)], capture_output=True,
                         text=True, timeout=20)
    # Only synthetic credentials are present in these files.
    if (run.returncode == 0) != expected:
        raise AssertionError(f"check {path.name}: {run.stdout} {run.stderr}")
    print(f"PASS: check {path.name} ({'accepted' if expected else 'rejected'})", flush=True)
    return run.stderr + run.stdout


@contextmanager
def running(binary, path, ports):
    with tempfile.TemporaryFile() as log:
        process = subprocess.Popen([binary, "run", "-c", str(path)], stdout=log, stderr=log)
        try:
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline:
                if process.poll() is not None:
                    break
                try:
                    for p in ports:
                        with socket.create_connection(("127.0.0.1", p), timeout=.2):
                            pass
                    break
                except OSError:
                    time.sleep(.1)
            else:
                raise AssertionError("listener readiness timed out")
            if process.poll() is not None:
                raise AssertionError("sing-box exited before test")
            yield
        except BaseException:
            log.seek(0)
            print(log.read().decode(errors="replace")[-4000:], file=sys.stderr)
            raise
        finally:
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(5)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait(5)


@contextmanager
def connect(inbound, destination, port):
    with socket.create_connection(("127.0.0.1", inbound), timeout=6) as s:
        s.settimeout(6)
        s.sendall(b"\x05\x01\x00")
        assert exact(s, 2) == b"\x05\x00"
        ip = ipaddress.IPv4Address(destination)
        s.sendall(b"\x05\x01\x00\x01" + ip.packed + struct.pack("!H", port))
        version, status, reserved, atyp = exact(s, 4)
        assert version == 5 and reserved == 0
        read_address(s, atyp)
        exact(s, 2)
        if status:
            raise ConnectionError("SOCKS request rejected")
        yield s


def request(inbound, destination="192.0.2.80"):
    with connect(inbound, destination, 8080) as s:
        s.sendall(b"TEST")
        return exact(s, 1)


def dns(inbound, name):
    question = b"".join(bytes([len(x)]) + x.encode("ascii") for x in name.split(".")) + b"\0"
    query = struct.pack("!HHHHHH", 123, 0x0100, 1, 0, 0, 0) + question + b"\x00\x01\x00\x01"
    with connect(inbound, "192.0.2.53", 53) as s:
        s.sendall(struct.pack("!H", len(query)) + query)
        response = exact(s, struct.unpack("!H", exact(s, 2))[0])
    rcode = response[3] & 15
    if rcode:
        return rcode, None
    assert struct.unpack("!H", response[6:8])[0] == 1
    return rcode, str(ipaddress.IPv4Address(response[-4:]))


def fakeip(config, duplicate=False):
    cfg = copy.deepcopy(config)
    cfg["dns"]["servers"].append({"type": "fakeip", "tag": "test-fakeip",
                                  "inet4_range": "198.18.0.0/15"})
    if duplicate:
        cfg["dns"]["servers"].append({"type": "fakeip", "tag": "another-fakeip",
                                      "inet4_range": "198.20.0.0/15"})
    # The real/block/fresh rules retain their priority. Only the default
    # per-inbound DNS rule is preceded by this FakeIP A-query rule.
    rules = []
    for rule in cfg["dns"]["rules"]:
        if set(rule) == {"inbound", "action", "server"}:
            rules.append({"inbound": rule["inbound"], "query_type": ["A"],
                          "action": "route", "server": "test-fakeip"})
        rules.append(rule)
    cfg["dns"]["rules"] = rules
    return cfg


def main(binary):
    with tempfile.TemporaryDirectory() as directory, \
            upstream(b"A", "203.0.113.10") as a, upstream(b"B", "203.0.113.20") as b:
        ports = free_ports(3)
        original = candidate(ports[:2], [a, b])
        # This invokes the actual schema checker on the TPROXY config.
        check(binary, write_config(directory, "tproxy", original))
        duplicate = fakeip(original, duplicate=True)
        error = check(binary, write_config(directory, "multiple-fakeip", duplicate), expected=False)
        assert "multiple fakeip" in error.lower(), error
        check(binary, write_config(directory, "single-fakeip", fakeip(original)))

        live = copy.deepcopy(original)
        for inbound in live["inbounds"]:
            inbound["type"] = "socks"
        live["inbounds"].append({"type": "socks", "tag": "unknown-test-in",
                                 "listen": "127.0.0.1", "listen_port": ports[2]})
        config_path = write_config(directory, "loopback", live)
        check(binary, config_path)
        with running(binary, config_path, ports):
            assert request(ports[0]) == b"A"
            assert request(ports[1]) == b"B"
            for _ in range(2):
                assert dns(ports[0], "cache.example") == (0, "203.0.113.10")
                assert dns(ports[1], "cache.example") == (0, "203.0.113.20")
            # A transport may establish more than one CONNECT (e.g. reconnect
            # or retry). Record actual DNS messages independently. The safety
            # invariant is the answer returned to each inbound, not a fixed
            # number of upstream TCP connections or cache hits.
            assert a.queries and b.queries
            print(f"DNS observation: upstream A={len(a.queries)} queries, "
                  f"B={len(b.queries)} queries for two client requests each", flush=True)
            count = (len(a.requests), len(b.requests))
            assert dns(ports[0], "blocked.example")[0] == 5
            try:
                request(ports[2])
            except (OSError, EOFError):
                pass
            else:
                raise AssertionError("unknown inbound was not rejected")
            assert count == (len(a.requests), len(b.requests))
        print("PASS: isolated TCP routes and DNS answers, reject policy and unknown inbound", flush=True)
        shared = fakeip(live)
        config_path = write_config(directory, "loopback-fakeip", shared)
        check(binary, config_path)
        with running(binary, config_path, ports):
            code, ip = dns(ports[0], "fake.example")
            assert code == 0 and ipaddress.IPv4Address(ip) in ipaddress.IPv4Network("198.18.0.0/15")
            assert dns(ports[1], "fake.example") == (0, ip)
            assert request(ports[0], ip) == b"A"
            assert request(ports[1], ip) == b"B"
            assert ("fake.example", 8080) in a.requests and ("fake.example", 8080) in b.requests
        print("PASS: shared FakeIP mapping routes through the correct individual outbounds", flush=True)


if __name__ == "__main__":
    main(sys.argv[1])
