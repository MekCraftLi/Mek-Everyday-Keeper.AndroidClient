# Mek-Everyday-Keeper Android · Design System (`DESIGN.md`)

> Synthesized from four anti-AI-slop design skills:
> 1. **`pbakaus/impeccable`** (`impeccable.style`) — `/distill`, `/quieter`, `/polish`, anti-pattern linting
> 2. **`anthropics/skills@frontend-design`** — definitive aesthetic direction, intentional typography, restrained color dosage
> 3. **`emilkowalski/skills` (`emil-design-eng`)** — tactile craft, crisp surface hierarchy, real-world interaction clarity
> 4. **`LeoStehlik/no-slop-ui` & Dieter Rams** — *Less, but better*; zero decorative clutter

---

## 1. Aesthetic Direction: Warm Paper & Architectural Instrument (亮色暖纸墨韵)

A personal daily keeper and physical door-lock tool should feel like a calm, high-contrast physical instrument (Braun / Dieter Rams / Japanese stationery) rather than a dark neon developer dashboard.

### Color Tokens (Light Mode Only)

| Token | Hex | Role |
|---|---|---|
| `Canvas` | `#F6F5F1` | Warm Alabaster paper background (zero pure-white glare) |
| `Surface` | `#FFFFFF` | Primary flat sheet surface (separated by luminance + `0.5dp–1dp` hairline) |
| `SurfaceSubtle` | `#EFECE6` | Recessed track, segmented rail, muted input container |
| `Border` | `#E5E2DA` | Hairline divider (`0.5dp–1dp`), never thick bright strokes |
| `TextPrimary` | `#1C1B18` | Deep charcoal ink (WCAG AAA on `#FFFFFF`) |
| `TextSecondary` | `#57534E` | Warm stone secondary prose |
| `TextMuted` | `#8A847C` | Quiet timestamps, captions, axis ticks |
| `Primary` (Pine Ink) | `#1B5E4B` | Primary actions, active nav state, live success |
| `PrimarySoft` | `#E6F1ED` | Subtle wash for primary active pills / highlight states |
| `Warm` (Terracotta) | `#B45309` | Warnings, relay fallback, timeline scrubber cursor |
| `Danger` (Brick Red) | `#B9382C` | Errors, destructive actions, expired keys |
| `Info` (Slate Blue) | `#2F5D8C` | Secondary telemetry, LAN route, diagnostic emphasis |

---

## 2. Anti-AI-Slop Guardrails (Hard Bans)

1. **No AI Purple/Indigo Dark SaaS Defaults**: Replaced `#09090B` + `#6366F1` with warm stone paper `#F6F5F1` and architectural pine `#1B5E4B`.
2. **No Cards-in-Cards**: Never nest bordered rounded boxes inside bordered rounded boxes. Group related items inside a single flat white paper surface separated by `0.5dp` hairlines.
3. **No Pill-Badge Soup**: Do not float glowing rounded pills with colored dots on every heading and row. Use quiet inline typography and reserve a single `6dp` status dot for live physical states (door nearby, daemon running, route active).
4. **No Decorative Icon Circles**: Avoid wrapping every section icon inside a tinted circle/rounded square. Let typography, whitespace, and alignment create hierarchy.
5. **Tabular Numerals (`tnum`)**: All durations, RTT ms, battery %, timestamps, and counters use `fontFeatureSettings = "tnum"`.

---

## 3. Information Triage (4 Calm Tabs)

Collapsed 5 fragmented tabs (`今日 / 采样 / 门锁 / 链路 / 设置`) into **4 purpose-driven tabs**:

1. **今日 (Today)**: Editorial screen-time summary (hero figure + compact segmented bar), interactive timeline scrubber + concise recent activity feed, 24h rhythm bars, top apps hairline directory.
2. **门锁 (Door)**: Everyday action first — large unmistakable **One-Tap Unlock** control with live proximity/battery + automatic **开锁时间记录**. Developer tools (BLE scan, read-only GATT, BTSnoop, `lockData`/Hex decoder, protocol baseline, saved reports) are cleanly tucked into a secondary **"通信分析与报告"** workspace switch.
3. **守护 (Guard & Link)**: Unified background operations — 60s daemon & immediate sync controls, Shizuku capture switches, compact Outbox gallery dock, and 4-route auto-failover + latency/speed probe.
4. **设置 (Settings)**: Clean grouped hairline lists for system permissions readiness and server/device identity.
