# Third-party notices

Multi-Muse is an independent Rust implementation inspired by the feature set and
design of **muse-switcher** (https://github.com/lucaisgrowing/muse-switcher),
which is distributed under the MIT License. Its copyright and permission notice
are reproduced below as that license requires.

Some feature ideas (split view, groups, hibernation, PIN lock, text cards,
prompt broadcast, mini window, backup) were inspired by **MuseDesk**
(https://github.com/Uki1206/muse-desk). No MuseDesk source code or assets are
included in Multi-Muse; all code was written independently.

The Android app uses AndroidX and Jetpack Compose libraries (Apache License 2.0).

---

MIT License

Copyright (c) 2026 muse-switcher contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

---

## Connection component (mm-gate)

Since v0.5.0, Multi-Muse ships a helper program, **mm-gate** (`mm-gate.exe` on
Windows, `libmmgate.so` in the Android app), that provides the VLESS, VMess,
SOCKS5, HTTP proxy and SSH tunnel connection modes. Its own code (folder
`gateway/`) is part of Multi-Muse (MIT). It is built with Go
(https://go.dev, BSD-3-Clause) and links the following libraries, unmodified:

- **Xray-core** (https://github.com/XTLS/Xray-core), version v26.12.22
  (commit cb0b20ee851d), licensed under the **Mozilla Public License 2.0**.
  Xray-core is used as an unmodified library. Its complete source code is
  available at https://github.com/XTLS/Xray-core/tree/v26.12.22 and the license
  text at https://www.mozilla.org/MPL/2.0/.
- **golang.org/x/crypto/ssh** (BSD-3-Clause) for the SSH tunnel.

Full list of Go modules compiled into mm-gate, with their licenses. The
license texts are included in each module's source, available from the
module path.

| Module | Version | License |
|---|---|---|
| github.com/apernet/quic-go | v0.65.1-0.20261109005002-2895f039137a | MIT |
| github.com/ghodss/yaml | v1.0.1-0.20220118164431-d8423dcdf344 | MIT |
| github.com/google/gopacket | v1.1.19 | BSD-3-Clause |
| github.com/google/uuid | v1.6.0 | BSD-3-Clause |
| github.com/gorilla/websocket | v1.5.3 | BSD-2-Clause |
| github.com/huin/goupnp | v1.2.0 | BSD-2-Clause |
| github.com/jackpal/go-nat-pmp | v1.0.2 | Apache-2.0 |
| github.com/juju/ratelimit | v1.0.2 | LGPL-3.0 with static-linking exception |
| github.com/klauspost/compress | v1.20.4 | Apache-2.0 |
| github.com/klauspost/cpuid/v2 | v2.4.2 | MIT |
| github.com/koron/go-ssdp | v0.0.4 | MIT |
| github.com/libp2p/go-nat | v1.0.1-0.20250821073202-01afc089f138 | Apache-2.0 |
| github.com/libp2p/go-netroute | v0.2.1 | BSD-3-Clause |
| github.com/miekg/dns | v1.1.74 | BSD-3-Clause |
| github.com/molecule-man/go-brrr | v1.2.0 | MIT |
| github.com/pelletier/go-toml | v1.9.5 | Apache-2.0 |
| github.com/pion/dtls/v3 | v3.1.5 | MIT |
| github.com/pion/logging | v0.2.4 | MIT |
| github.com/pion/stun/v3 | v3.1.7 | MIT |
| github.com/pion/transport/v4 | v4.1.0 | MIT |
| github.com/pires/go-proxyproto | v0.16.0 | Apache-2.0 |
| github.com/quic-go/qpack | v0.6.0 | MIT |
| github.com/refraction-networking/utls | v1.8.3-0.20261108164504-a13c59ffe98b | BSD-3-Clause |
| github.com/robfig/cron/v3 | v3.0.1 | MIT |
| github.com/vishvananda/netlink | v1.3.1 | Apache-2.0 |
| github.com/vishvananda/netns | v0.0.5 | Apache-2.0 |
| github.com/wlynxg/anet | v0.0.5 | BSD-3-Clause |
| github.com/xtls/reality | v0.0.0-20261108101329-4bb46b2afd8b | MPL-2.0 |
| github.com/xtls/xray-core | v1.260327.1-0.20261222153708-cb0b20ee851d | MPL-2.0 |
| github.com/yuin/gopher-lua | v1.1.2 | MIT |
| go4.org/netipx | v0.0.0-20231129151722-fdeea329fbba | BSD-3-Clause |
| golang.org/x/crypto | v0.62.0 | BSD-3-Clause |
| golang.org/x/crypto/x509roots/fallback | v0.0.0-20261020153306-9f2b28d4331a | BSD-3-Clause |
| golang.org/x/exp | v0.0.0-20240506185415-9bf2ced13842 | BSD-3-Clause |
| golang.org/x/net | v0.65.0 | BSD-3-Clause |
| golang.org/x/sync | v0.25.0 | BSD-3-Clause |
| golang.org/x/sys | v0.51.0 | BSD-3-Clause |
| golang.org/x/text | v0.45.0 | BSD-3-Clause |
| golang.zx2c4.com/wireguard | v0.0.0-20250521234502-f333402bd9cb | MIT |
| google.golang.org/genproto/googleapis/rpc | v0.0.0-20260921155816-b14227669459 | Apache-2.0 |
| google.golang.org/grpc | v1.86.0 | Apache-2.0 |
| google.golang.org/protobuf | v1.36.12 | BSD-3-Clause |
| gopkg.in/yaml.v2 | v2.4.0 | Apache-2.0 |
| layeh.com/gopher-luar | v1.0.11 | MPL-2.0 |
| lukechampine.com/blake3 | v1.5.3 | MIT |

The Android app also uses AndroidX Webkit `ProxyController` (Apache License 2.0).

---

Multi-Muse is built with Tauri (https://tauri.app, MIT/Apache-2.0) and uses
Microsoft Edge WebView2. "Muse" and "Meta" are trademarks of Meta Platforms,
Inc. Multi-Muse is not affiliated with or endorsed by Meta.
