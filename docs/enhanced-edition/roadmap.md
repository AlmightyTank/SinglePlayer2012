# SinglePlayer2012 Enhanced Edition — versioned roadmap

Source of scope: [MPS-01](v0.0B-master-product-specification.md). v0.0A is a completed static audit, v0.0B awaits merge; all later slices planned, not implemented. Version identifiers are fork milestones, not upstream release tags. Each lettered slice is one reviewable PR; split only through documented roadmap amendment, never skip predecessors without approval.

| Milestone | Slices and deliverables | Exit criteria |
|---|---|---|
| v0.0A | Source audit and gap register | Static findings pinned; runtime unknowns explicit |
| v0.0B | Product specification, audit and roadmap | Documentation-only PR; approval by merge |
| v0.0C | A: authoritative bot architecture; B: bounded goals/planner/scheduler and native action contracts | State/decision boundaries, budgets, failure/replay design and test matrix approved |
| v0.0D | A: save and migration design; B: ownership, trade/GE ledger and compatibility design | Ownership invariants, migrations, crash semantics and economy source/sink rules approved |
| v0.0E | A: content inventory/certification design; B: custom features, game modes and UX | Content IDs, licensing boundaries, priorities and acceptance catalog approved |
| v0.0F | A: reproducible baseline builds; B: fixture/test harness, PR gates | Pinned dependencies, headless tests, platform smoke and local acceptance instructions; no gameplay changes |
| v0.1 | A: baseline startup/login and network isolation; B: save/HD/platform regression; C: content certification inventory and confirmed defects | Authorized-cache offline baseline tested; report unsupported content, no feature regression |
| v0.2 | A: persistent bot identity and state; B: ownership persistence; C: migration and recovery | Legacy XP and human saves preserved; complete bot restart round trip, one canonical identity |
| v0.3 | A: utility goals; B: plan/action lifecycle and bounded scheduling; C: personalities and observability | Legal actions only, retries bounded, reproducible goals and no starvation |
| v0.4 | A: regional navigation graph; B: native movement/transport; C: congestion/recovery | Reachable routes, lawful gates/costs and failure recovery certified |
| v0.5 | A: inventory transactions and banking; B: supplies, gear and upgrades; C: remove free stock/reset in enhanced mode | Exact conservation and earned supplies, safe full inventory and restarts |
| v0.6 | A: woodcutting; B: mining; C: fishing; D: integrated gather-bank routes | Three native skills certified, resource depletion and banking preserved |
| v0.7 | A: cooking/firemaking; B: smithing; C: crafting/fletching; D: herblore | Six production skills certified; exact inputs/outputs and level gates |
| v0.8 | A: autonomous PvM/targeting; B: melee/ranged/magic/Constitution; C: Prayer and death recovery; D: Slayer | Eight combat/Slayer skills certified; fair XP, food/ammo/runes, death and loot |
| v0.9 | A: agility/thieving; B: farming/hunter; C: runecrafting/summoning; D: construction; E: Dungeoneering individual route/party integration contract | Remaining eight skills certified; party-dependent floor acceptance finalized in v0.15; all 25 tracked |
| v0.10 | A: bot wealth and market escrow; B: GE matching and cancel; C: direct trading; D: market pricing, source/sink and simulations | No synthetic offers in enhanced mode; atomic conservation, bounded liquidity |
| v0.11 | A: quest adapter framework; B: starter quests; C: prerequisite chains and unlocks | Native actions and one-time rewards; catalog certified quests |
| v0.12 | A: persistent recruitment/party roles; B: follow/assist and fair rewards | Canonical bot identity and individual XP/loot, no duplicate helper rewards |
| v0.13 | A: relationships and social schedules; B: clan goals and recruitment; C: highscores/competitions | Persistent lawful memberships and meaningful reputation |
| v0.14 | A: boss planning/supply; B: native encounter mechanics; C: team rewards | Certified boss teams can prepare, fight, recover and progress |
| v0.15 | A: Pest Control; B: Dungeoneering parties; C: other certified minigames | Native objectives and rewards, fair teams, no free wins |
| v0.16 | A: lawful bot PvP; B: wilderness risk and recovery; C: bot teams | No safe-zone combat, item/XP conservation and level rules |
| v0.17 | A: collection log/kill counters; B: achievements/journal | Actual events, unique rewards and persistence |
| v0.18 | A: Standard/Ironman/Hardcore/Sandbox rules; B: daily/weekly challenges | Mode isolation, restrictions and no mandatory chores |
| v0.19 | A: original quest framework/content pack; B: quest chain; C: procedural contracts/treasure trails | 10 original quests and 20 contract/templates target, validated rewards and optional packs |
| v0.20 | A: custom dungeons; B: custom bosses; C: items, upgrades, Slayer/housing expansion | 3 dungeons, 3 bosses, 50 original item definitions target; certified balance and rights |
| v0.21 | A: world event scheduler; B: invasions/bosses; C: traders/shortages | 10 event types target, bounded simulation, recovery |
| v0.22 | A: grounded local chat; B: persistent memories/optional templates | No mandatory model, bounded context/queues and safe read-only grounding |
| v0.23 | A: desktop launcher/world profiles; B: backup/migration settings; C: population, XP/drop, graphics, content and optional offline controls | Independent worlds and offline startup, recoverable backups |
| v0.24 | A: content schema/editor; B: validation, previews and pack manager | Namespaced versioned packs, safe import/export, no asset redistribution |
| v0.25 | A: 100/250/500 benchmarks; B: 1000/2000 scale and fidelity; C: soak and tuning | PERF-01 evidence, certified tiers and no skipped costs |
| v0.26 | A: full regression/content certification; B: economic and bot balance; C: compatibility/security/rights audit | REL-01 evidence, no critical/high blockers |
| v0.27 | A: local single-player beta; B: release candidate fixes and recovery rehearsal | User acceptance, no unresolved release blockers |
| v1.0 | Enhanced Edition release | All REL-01 gates; explicit approved exceptions only |

## Dependency and delivery rules
Linear ordering is the default. Native action contracts precede automation, persistent ownership precedes banking, banking precedes real gathering and market, combat precedes party rewards, party framework precedes boss/minigame automation. Earlier slices may introduce interfaces/fixtures but not implement later scope. v0.9E may certify a native solo route where supported; party-dependent Dungeoneering final certification is explicitly deferred to v0.15B. GE agents before autonomous questing ensure supply chains support progression. No new graphical assets in planning; preserve HD. Original content may be planned earlier but implementation waits for foundational gates.

For every PR: verify previous merged slice and main SHA; check open/closed PRs and branches for duplicates; scope and requirement IDs; source changes and migrations; automated tests and local validation where available; record failures/unrun tests and blockers; request review. Merge only after applicable checks and owner approval. No automatic release/deployment. Existing upstream workflows preserved; any new CI policy proposed separately in v0.0F. No paid services. Build artifacts not uploaded by planning slices.

## Next slice
v0.0C — Autonomous Bot Architecture: document headless player ownership boundary, canonical identity, capability adapters, observation contracts, utility scoring, plan/action lifecycle, scheduler budgets, fairness, cancellation, persistence boundaries, recovery, interaction with native Darkan systems, and test fixtures. No gameplay implementation.
