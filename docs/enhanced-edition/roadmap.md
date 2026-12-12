# SinglePlayer2012 Enhanced Edition — versioned roadmap

Source of scope: [MPS-01](v0.0B-master-product-specification.md). v0.0A static audit completed; v0.0B–v0.0D approved by merged PRs #1–#3; v0.0E proposes native-first scope amendment, approval by merge. Later slices planned, not implemented. Original content deferred until after v1.0 and requires separate approval. Version identifiers are fork milestones, not upstream release tags. Each lettered slice is one reviewable PR; split only through documented roadmap amendment, never skip predecessors without approval.

| Milestone | Slices and deliverables | Exit criteria |
|---|---|---|
| v0.0A | Source audit and gap register | Static findings pinned; runtime unknowns explicit |
| v0.0B | Product specification, audit and roadmap | Documentation-only PR; approval by merge |
| v0.0C | A: authoritative bot architecture; B: bounded goals/planner/scheduler and native action contracts | State/decision boundaries, budgets, failure/replay design and test matrix approved |
| v0.0D | A: save and migration design; B: ownership, trade/GE ledger and compatibility design | Ownership invariants, migrations, crash semantics and economy source/sink rules approved |
| v0.0E | A: native content inventory and evidence classification; B: native completion, prerequisites, game modes and certification scope; revise MPS-01 | Native registry/group inventory, source/runtime distinctions, restoration priorities and acceptance catalog approved; no original content required |
| v0.0F | A: reproducible baseline builds; B: fixture/test harness, PR gates | Pinned dependencies, headless tests, platform smoke and local acceptance instructions; no gameplay changes |
| v0.1 | A: baseline startup/login and network isolation; B: save/HD/platform regression; C: runtime native content registration, cache-backed inventory and defect triage | Authorized-cache offline baseline tested; assign statuses, prerequisite graph and owner-reviewed release matrix; no feature regression |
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
| v0.17 | A: certify native achievements, task sets and reward counters; B: native journals, task progress and diagnostic records | Actual native event/reward progression, no duplicate rewards; non-native collection log deferred unless separately approved |
| v0.18 | A: Standard/Ironman/Hardcore/Sandbox local rules and compatibility; B: native activities/challenge eligibility and mode regression | Mode isolation and restrictions, no mandatory new challenges or original reward content |
| v0.19 | A: native quest registration/route backlog; B: restore required missing/partial quest chains and partner mechanics; C: native treasure trails and quest-gate verification | Required quest dependency closure certified, no fake completion or original quests |
| v0.20 | A: native boss/dungeon and encounter backlog; B: native equipment, item, shop and Slayer gaps; C: housing and remaining skill/activity defects | Required native encounter and item/skill/housing paths certified; no original equipment/bosses/dungeons |
| v0.21 | A: native region, transport and access audit; B: restore required regional interactions and event/respawn behavior; C: cross-region prerequisite and offline accessibility regression | Required native routes and content dependencies certified; no original dynamic world events |
| v0.22 | A: grounded local chat; B: persistent memories/optional templates | No mandatory model, bounded context/queues and safe read-only grounding |
| v0.23 | A: desktop launcher/world profiles; B: backup/migration settings; C: population, XP/drop, graphics, native compatibility and optional offline controls | Independent worlds and offline startup, recoverable backups |
| v0.24 | A: native manifest and certification diagnostics; B: reference/gate validation and restoration regression tooling | Versioned native inventory and repeatable reports; no original content studio or pack authoring |
| v0.25 | A: 100/250/500 benchmarks; B: 1000/2000 scale and fidelity; C: soak and tuning | PERF-01 evidence, certified tiers and no skipped costs |
| v0.26 | A: full native content and bot regression; B: economic and bot balance; C: compatibility/security/rights audit and required matrix closure | REL-01/NC01–NC09 evidence, no critical/high blockers, explicit unsupported list |
| v0.27 | A: local single-player beta; B: release candidate fixes and recovery rehearsal | User acceptance, no unresolved release blockers |
| v1.0 | Authentic 2012 single-player release | All REL-01 and NATIVE-01 gates; explicit approved exceptions only; no original content quota |

## Dependency and delivery rules
Linear ordering is the default. Native action contracts precede automation, persistent ownership precedes banking, banking precedes real gathering and market, combat precedes party rewards, party framework precedes boss/minigame automation. Earlier slices may introduce interfaces/fixtures but not implement later scope. v0.9E may certify a native solo route where supported; party-dependent Dungeoneering final certification is explicitly deferred to v0.15B. GE agents before autonomous questing ensure supply chains support progression. No new graphical assets in planning; preserve HD. Native restoration is not original content: use evidence for authentic mechanics and defer speculative new features. Original content, procedural contracts, invented equipment, bosses/dungeons, dynamic events and content studio are post-v1.0 options only; no automatic v2.0 commitment. Keep milestone identifiers stable; v0.19–v0.21 and v0.24 now cover native completion/tooling. Non-native collection log and new challenges are deferred unless separately approved. Earlier architecture documents remain valid for native actions; any original-content references are superseded by this MPS revision.

For every PR: verify previous merged slice and main SHA; check open/closed PRs and branches for duplicates; scope and requirement IDs; source changes and migrations; automated tests and local validation where available; record failures/unrun tests and blockers; request review. Merge only after applicable checks and owner approval. No automatic release/deployment. Existing upstream workflows preserved; any new CI policy proposed separately in v0.0F. No paid services. Build artifacts not uploaded by planning slices.

## Current slice
v0.1A was accepted by the owner and merged in PR #6 at `05937374ac4d0682f86b18ef65e09ca4f277b6de`. v0.1B was accepted and merged in PR #7 at `ac4f17362f16d370367057190f88a664fa543b4a`. v0.1C was accepted and merged in PR #8 at `60edfc16a85b58fe2e98d5725b2b2e4fdb28e4f9` after [native runtime registration, cache-backed inventory and defect triage](v0.1C-native-runtime-inventory.md). v0.2A persisted [bot identity and state](v0.2A-persistent-bot-identity.md) and merged in PR #9 at `2e37a11005b83246bdbabe9d8ea1a713971d5b82`. v0.2B persisted [bot ownership](v0.2B-bot-ownership.md) and merged in PR #10 at `f2d382c`. v0.2C implements [bot migration and recovery](v0.2C-migration-recovery.md) and awaits owner review. Preserve Java 24/Gradle pins and the authorized-cache boundary. No new gameplay content, asset uploads or dependency upgrades.

## Post-v1.0 optional expansion (not approved work)
Possible future original content, original assets, new challenges, collection log, dynamic events, new equipment and content creation tools may be proposed after v1.0 hands-on play. A separate specification and explicit approval are required; no release date or quantities committed.
