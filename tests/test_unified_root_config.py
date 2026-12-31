"""Host-only configuration tests. Do not start sing-box or touch networking."""
import copy
import importlib.util
import json
import pathlib
import re
import subprocess
import sys
import tempfile
import unittest

SCRIPT = pathlib.Path(__file__).resolve().parents[1] / "scripts/unified-root-config.py"
spec = importlib.util.spec_from_file_location("unified_root", SCRIPT)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


def generated(listener, host="192.0.2.10", target="socks"):
    """Shape produced by change(), apply_options() and hs_render()."""
    outbound = {"type": "socks", "tag": "proxy", "server": host,
                "server_port": 1080, "version": "5",
                "username": "example-user", "password": "fake:password"}
    dns = {"type": "https", "tag": "remote-dns", "server": "8.8.8.8",
           "server_port": 443, "path": "/dns-query",
           "tls": {"enabled": True, "server_name": "dns.google"}, "detour": "proxy"}
    if target != "socks":
        outbound = {"type": "direct", "tag": "proxy"}
        if target == "vpn":
            outbound["bind_interface"] = "tun0"
        else:
            del dns["detour"]
    return {
        "log": {"level": "warn"},
        "dns": {"servers": [dns], "final": "remote-dns", "strategy": "ipv4_only",
                "rules": [
                    {"domain_suffix": ["blocked.example"], "action": "reject"},
                    {"domain_suffix": ["fresh.example"], "action": "route",
                     "server": "remote-dns", "disable_cache": True}]},
        "inbounds": [{"type": "tproxy", "tag": "tproxy-in", "listen": "127.0.0.1",
                      "listen_port": listener}],
        "outbounds": [outbound],
        "route": {"rules": [{"port": 53, "action": "hijack-dns"},
                            {"action": "sniff"}, {"protocol": "dns", "action": "hijack-dns"}],
                  "final": "proxy", "default_domain_resolver": "remote-dns"}
    }


class UnifiedConfigTests(unittest.TestCase):
    def test_live_source_renderer_with_fake_profiles(self):
        # Exercise the real installed-tool generators, not just hand-built JSON.
        # Replace requirements, engine launch/check and interface queries with
        # local no-op fixtures; the functions only write test configurations.
        installer = SCRIPT.parents[1] / "app/src/main/assets/alsayed-install-v4.2.3-arm64.sh"
        body = installer.read_text()
        names = ("dns_provider", "dns_render", "apply_dns", "options_read",
                 "apply_options", "apply_transport", "change", "hs_render")
        functions = []
        for name in names:
            match = re.search(r"(?m)^" + name + r"\(\)\{\n[\s\S]*?^\}$(?!\nJSON)", body)
            self.assertIsNotNone(match, name)
            functions.append(match.group())
        harness = "\n".join(functions) + r"""
requirements(){ :; }
install_engine(){ :; }
hs_vpn_index(){ echo 7; }
hs_vpn_ready(){ :; }
err(){ return 1; }
BASE="$1"
HS="$BASE/tether-run"
mkdir -p "$HS" "$BASE/profiles"
BIN=/bin/true
PORT=1536
CFG="$BASE/phone.json"
transport=both
printf 'google|https|-|-|-|-\n' > "$BASE/dns-provider"
printf '1|0\nblock|blocked.example\nfresh|fresh.example\n' > "$BASE/dns-policy"
printf '111\n' > "$BASE/network-options"
printf '192.0.2.10:1080:example:fake:phone\n' | HS_RENDER=1 TEST_ONLY=2 change || exit 11
mv "$CFG.new" "$CFG" || exit 12
printf 'test\n198.51.100.10:1080:example:fake:hotspot\ntcp\n' > "$BASE/profiles/test.profile"
hs_render test 26100 || exit 13
hs_render direct 26101 || exit 14
VPN_IF=tun0
hs_render vpn 26102 || exit 15
"""
        with tempfile.TemporaryDirectory() as directory:
            proc = subprocess.run(["sh", "-c", harness, "fixture", directory],
                                  capture_output=True, text=True)
            self.assertEqual(proc.returncode, 0, f"renderer stage {proc.returncode}")
            base = pathlib.Path(directory)
            originals = [module.load_json(base / path) for path in
                         ("phone.json", "tether-run/test.json", "tether-run/direct.json",
                          "tether-run/vpn.json")]
            result = module.compose(originals)
            self.assertEqual([x["listen_port"] for x in result["inbounds"]],
                             [1536, 26100, 26101, 26102])
            self.assertIn({"network": "udp", "action": "reject", "inbound": ["root-in-26100"]},
                          result["route"]["rules"])
            self.assertNotIn("detour", result["dns"]["servers"][2])
            self.assertEqual(result["outbounds"][3]["bind_interface"], "tun0")

    def test_three_profiles(self):
        a, b, c = [generated(p, host) for p, host in
                   ((1536, "192.0.2.10"), (26100, "198.51.100.10"), (26101, "203.0.113.10"))]
        b["route"]["rules"].append({"network": "udp", "action": "reject"})
        c["outbounds"][0]["udp_over_tcp"] = True
        c["outbounds"][0]["tcp_fast_open"] = True
        source = [a, b, c]
        original = copy.deepcopy(source)
        result = module.compose(source)
        self.assertEqual(source, original)
        self.assertEqual(len(result["inbounds"]), 3)
        self.assertEqual(len(result["outbounds"]), 3)
        self.assertEqual(len(result["dns"]["servers"]), 3)
        for port, cfg in zip((1536, 26100, 26101), source):
            n, o, d = f"root-in-{port}", f"root-out-{port}", f"root-dns-{port}"
            inbound_rules = [r for r in result["route"]["rules"] if r["inbound"] == [n]]
            dns_rules = [r for r in result["dns"]["rules"] if r["inbound"] == [n]]
            self.assertEqual([{k: v for k, v in r.items() if k != "inbound"}
                              for r in inbound_rules[:-1]], cfg["route"]["rules"])
            self.assertEqual(inbound_rules[-1], {"inbound": [n], "action": "route", "outbound": o})
            self.assertEqual(dns_rules[0]["action"], "reject")
            self.assertEqual(dns_rules[1]["server"], d)
            self.assertTrue(dns_rules[1]["disable_cache"])
            self.assertEqual(dns_rules[-1]["server"], d)
            server = next(x for x in result["dns"]["servers"] if x["tag"] == d)
            self.assertEqual(server["detour"], o)
            out = next(x for x in result["outbounds"] if x["tag"] == o)
            self.assertEqual({k: v for k, v in out.items() if k != "tag"},
                             {k: v for k, v in cfg["outbounds"][0].items() if k != "tag"})
        for rules in (result["route"]["rules"], result["dns"]["rules"]):
            self.assertEqual(rules[0], {"inbound": [x["tag"] for x in result["inbounds"]],
                                        "invert": True, "action": "reject"})
        self.assertTrue(result["dns"]["independent_cache"])

    def test_direct_and_bound_vpn(self):
        result = module.compose([generated(26100, target="direct"), generated(26101, target="vpn")])
        self.assertNotIn("detour", result["dns"]["servers"][0])
        self.assertEqual(result["dns"]["servers"][1]["detour"], "root-out-26101")
        self.assertEqual(result["outbounds"][1]["bind_interface"], "tun0")

    def test_disabled_cache_and_dns_variants(self):
        for protocol in ("https", "tls", "udp", "tcp"):
            configs = [generated(1536), generated(26100)]
            for cfg in configs:
                cfg["dns"]["disable_cache"] = True
                server = cfg["dns"]["servers"][0]
                server["type"] = protocol
                if protocol != "https":
                    del server["path"]
                if protocol in ("udp", "tcp"):
                    del server["tls"]
            result = module.compose(configs)
            self.assertTrue(result["dns"]["disable_cache"])
            self.assertNotIn("independent_cache", result["dns"])
            self.assertTrue(all(s["type"] == protocol for s in result["dns"]["servers"]))

    def test_fail_closed(self):
        baseline = generated(1536)
        mutants = []
        # No silent fallback or partial composition for unknown settings.
        cfg = generated(1536)
        mutants.append(cfg)
        cfg = generated(26100)
        cfg["inbounds"][0]["listen"] = "0.0.0.0"
        mutants.append(cfg)
        cfg = generated(26100)
        cfg["dns"]["servers"].append({"type": "fakeip", "tag": "fake-ip"})
        mutants.append(cfg)
        cfg = generated(26100)
        del cfg["dns"]["servers"][0]["detour"]
        mutants.append(cfg)
        cfg = generated(26100)
        cfg["dns"]["servers"][0]["server"] = "1.1.1.1"
        mutants.append(cfg)
        cfg = generated(26100)
        cfg["route"]["rules"].append({"action": "route", "outbound": "proxy"})
        mutants.append(cfg)
        cfg = generated(26100)
        cfg["route"]["rules"].pop(0)
        mutants.append(cfg)
        cfg = generated(26100)
        cfg["route"]["default_domain_resolver"] = "untrusted"
        mutants.append(cfg)
        cfg = generated(26100, target="vpn")
        cfg["outbounds"][0]["bind_interface"] = "lo"
        mutants.append(cfg)
        for idx, candidate in enumerate(mutants):
            with self.subTest(case=idx), self.assertRaises(module.UnsupportedConfig):
                module.compose([baseline, candidate])

    def test_cli_private_no_overwrite_no_secret_logging(self):
        with tempfile.TemporaryDirectory() as directory:
            p = pathlib.Path(directory)
            cfg, output = p / "input.json", p / "candidate.json"
            cfg.write_text(json.dumps(generated(1536)))
            def run():
                return subprocess.run([sys.executable, str(SCRIPT), str(output), str(cfg)],
                                      capture_output=True, text=True)
            proc = run()
            self.assertEqual(proc.returncode, 0)
            self.assertEqual(proc.stdout + proc.stderr, "")
            self.assertEqual(output.stat().st_mode & 0o777, 0o600)
            data = output.read_bytes()
            self.assertEqual(run().returncode, 1)
            self.assertEqual(output.read_bytes(), data)
            output.unlink()
            cfg.write_text('{"dns":{}, "dns":{}}')
            self.assertEqual(run().returncode, 1)
            self.assertFalse(output.exists())


if __name__ == "__main__":
    unittest.main()
