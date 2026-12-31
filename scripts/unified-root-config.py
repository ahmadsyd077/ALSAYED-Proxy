#!/usr/bin/env python3
"""Offline reference composer for a shared TPROXY core; NOT used at runtime.

Input: generated ALSAYED single-listener configurations (not arbitrary
sing-box JSON). No network access, subprocesses, routing, or PID changes.
Unsupported options fail the whole composition instead of silently falling
back to another user's proxy. Do not log inputs or the composed document.
"""
import copy
import ipaddress
import json
import os
import re
import sys


class UnsupportedConfig(ValueError):
    pass


def require(ok, reason):
    if not ok:
        raise UnsupportedConfig(reason)


def fields(value, required, optional=()):
    require(isinstance(value, dict) and set(required) <= value.keys()
            and value.keys() <= set(required) | set(optional),
            "unsupported configuration fields")


def one(value):
    require(isinstance(value, list) and len(value) == 1,
            "expected exactly one component (FakeIP is not supported yet)")
    return value[0]


def ipv4(value):
    try:
        return isinstance(value, str) and str(ipaddress.IPv4Address(value)) == value
    except ValueError:
        return False


def port(value):
    return type(value) is int and 1 <= value <= 65535


def scope(rule, inbound):
    return {**copy.deepcopy(rule), "inbound": [inbound]}


def compose(configs):
    """Return a *candidate* config with deterministic, port-scoped tags."""
    require(1 <= len(configs) <= 258, "invalid number of listeners")
    result = {
        "log": {"level": "warn"},
        "dns": {"servers": [], "rules": [], "strategy": "ipv4_only"},
        "inbounds": [], "outbounds": [], "route": {"rules": []}
    }
    dns = result["dns"]
    route = result["route"]
    used = set()
    common = None
    tags = []
    for cfg in configs:
        fields(cfg, ("log", "dns", "inbounds", "outbounds", "route"))
        require(cfg["log"] == result["log"], "unsupported logging")
        source_dns, source_route = cfg["dns"], cfg["route"]
        fields(source_dns, ("servers", "final", "strategy"), ("rules", "disable_cache"))
        fields(source_route, ("rules", "final", "default_domain_resolver"))
        require(source_dns["final"] == "remote-dns" and
                source_dns["strategy"] == "ipv4_only" and
                source_route["final"] == "proxy" and
                source_route["default_domain_resolver"] == "remote-dns",
                "unexpected default route / resolver")
        inp, out, server = map(copy.deepcopy, (one(cfg["inbounds"]),
                                               one(cfg["outbounds"]),
                                               one(source_dns["servers"])))
        fields(inp, ("type", "tag", "listen", "listen_port"))
        p = inp["listen_port"]
        require(inp["type"] == "tproxy" and inp["tag"] == "tproxy-in" and
                inp["listen"] == "127.0.0.1" and port(p) and p not in used,
                "invalid or duplicate TPROXY listener")
        used.add(p)
        i, o, d = (f"root-in-{p}", f"root-out-{p}", f"root-dns-{p}")
        tags.append(i)
        inp["tag"] = i

        require(isinstance(out, dict) and out.get("tag") == "proxy", "invalid outbound")
        if out.get("type") == "socks":
            fields(out, ("type", "tag", "server", "server_port", "version", "username", "password"),
                   ("tcp_fast_open", "udp_over_tcp"))
            require(ipv4(out["server"]) and port(out["server_port"]) and out["version"] == "5" and
                    all(isinstance(out[k], str) for k in ("username", "password")) and
                    all(type(out[k]) is bool for k in ("tcp_fast_open", "udp_over_tcp") if k in out),
                    "invalid SOCKS5 outbound")
        elif out.get("type") == "direct":
            fields(out, ("type", "tag"), ("bind_interface",))
            if "bind_interface" in out:
                require(isinstance(out["bind_interface"], str) and
                        re.fullmatch(r"[A-Za-z][A-Za-z0-9_.-]{0,14}", out["bind_interface"]) and
                        out["bind_interface"] != "lo", "invalid bound interface")
        else:
            raise UnsupportedConfig("unsupported outbound")
        out["tag"] = o

        fields(server, ("type", "tag", "server", "server_port"), ("path", "tls", "detour"))
        kind = server["type"]
        require(server["tag"] == "remote-dns" and ipv4(server["server"]) and
                port(server["server_port"]) and kind in ("https", "tls", "tcp", "udp"),
                "unsupported DNS server")
        if kind in ("https", "tls"):
            fields(server.get("tls"), ("enabled", "server_name"))
            require(server["tls"]["enabled"] is True and
                    isinstance(server["tls"]["server_name"], str) and
                    bool(server["tls"]["server_name"]), "invalid encrypted DNS")
        else:
            require("tls" not in server, "unexpected TLS settings")
        require(("path" in server) == (kind == "https") and
                ("path" not in server or isinstance(server["path"], str)
                 and server["path"].startswith("/")), "unexpected DNS path")
        is_direct = out["type"] == "direct" and "bind_interface" not in out
        require(("detour" not in server if is_direct else server.get("detour") == "proxy"),
                "DNS detour does not match the selected outbound")
        # Central DNS settings must match, but each listener has its own DNS tag
        # and detour. Never reuse the phone's proxy as a fallback.
        cache_disabled = source_dns.get("disable_cache", False)
        dns_rules = source_dns.get("rules", [])
        require(type(cache_disabled) is bool and isinstance(dns_rules, list),
                "unsupported DNS policy")
        policy = ({k: v for k, v in server.items() if k not in ("tag", "detour")},
                  cache_disabled, dns_rules)
        require(common is None or policy == common, "central DNS policies differ")
        common = policy
        server["tag"] = d
        if not is_direct:
            server["detour"] = o
        for rule in dns_rules:
            fields(rule, ("domain_suffix", "action"), ("server", "disable_cache"))
            require(isinstance(rule["domain_suffix"], list) and bool(rule["domain_suffix"]) and
                    all(isinstance(x, str) for x in rule["domain_suffix"]), "invalid DNS rule")
            if rule["action"] == "route":
                require(rule.get("server") == "remote-dns" and
                        type(rule.get("disable_cache", False)) is bool, "invalid DNS route")
                dns["rules"].append(scope({**rule, "server": d}, i))
            elif rule["action"] == "reject":
                require(set(rule) == {"domain_suffix", "action"}, "invalid DNS rejection")
                dns["rules"].append(scope(rule, i))
            else:
                raise UnsupportedConfig("unsupported DNS action")
        dns["rules"].append({"inbound": [i], "action": "route", "server": d})

        # Preserve rule order, including DNS hijack before transport rejection.
        # No rule from one listener is allowed to match another listener.
        require(isinstance(source_route["rules"], list) and
                {"port": 53, "action": "hijack-dns"} in source_route["rules"],
                "missing explicit DNS interception")
        allowed = ({"action": "sniff"},
                   {"network": "udp", "action": "sniff", "sniffer": ["quic"]},
                   {"port": 53, "action": "hijack-dns"},
                   {"protocol": "dns", "action": "hijack-dns"},
                   {"protocol": "quic", "action": "reject"},
                   {"network": "udp", "action": "reject"},
                   {"network": "tcp", "action": "reject"})
        for rule in source_route["rules"]:
            require(rule in allowed, "unsupported routing rule")
            route["rules"].append(scope(rule, i))
        route["rules"].append({"inbound": [i], "action": "route", "outbound": o})
        result["inbounds"].append(inp)
        result["outbounds"].append(out)
        dns["servers"].append(server)

    # For this prototype, DNS without a recognized inbound must fail closed.
    # The schema defaults are required by some core versions, but never used
    # for a matched listener; unknown listeners are explicitly rejected first.
    for rules in (route["rules"], dns["rules"]):
        rules.insert(0, {"inbound": tags, "invert": True, "action": "reject"})
    route["final"] = result["outbounds"][0]["tag"]
    dns["final"] = dns["servers"][0]["tag"]
    if common[1]:
        dns["disable_cache"] = True
    else:
        # Supported (though deprecated) in the currently targeted 1.14 family.
        # Requires validation against the actual installed binary.
        dns["independent_cache"] = True
    return result


def load_json(path):
    def unique(pairs):
        value = {}
        for key, item in pairs:
            require(key not in value, "duplicate JSON key")
            value[key] = item
        return value
    with open(path, encoding="utf-8") as f:
        return json.load(f, object_pairs_hook=unique)


def main():
    if len(sys.argv) < 3:
        print("Usage: unified-root-config.py OUTPUT INPUT [INPUT ...]", file=sys.stderr)
        return 2
    try:
        candidate = compose([load_json(p) for p in sys.argv[2:]])
        # No stdout with credentials, never overwrite a config, private mode.
        fd = os.open(sys.argv[1], os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            json.dump(candidate, f, indent=2)
            f.write("\n")
    except (ValueError, TypeError, KeyError, OSError):
        print("Candidate rejected or output could not be written; active configuration unchanged.",
              file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
