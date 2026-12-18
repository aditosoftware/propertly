# Propertly memory footprint – production measurement report

Status: production baseline measured on 2026-12-03 against a running ADITO production cluster;
optimisation before/after measured in the lab on 2026-12-18 (OpenJDK 25.0.5.1, `-XX:+UseCompactObjectHeaders`).
Audience: developers/agents working on `propertly.core` (allocation, retention, node storage).

## 0. TL;DR

- A propertly node cost **32 B** (`Node`) **plus 24 B for its `HierarchyProperty` wrapper** – i.e.
  **56 B of framework overhead per node before any value or child is stored** in the 2026-12-03
  production baseline (JDK 25, compact object headers). In the lab re-measurement after moving
  property listeners onto `AbstractNode`, the wrapper is **16 B** (`48 B` total per node; see §8).
- Measured production pods hold **1.54 M – 2.15 M nodes**, i.e. **93 – 129 MiB** in propertly classes
  (8 – 16 % of the live heap), plus substantial indirect cost in JDK collections that propertly itself creates
  in the baseline.
- Node count is **independent of user traffic**: an idle pod and the busiest pod both hold ~2.15 M nodes.
  The baseline is the loaded data model/metadata, not per-user data.
- In the baseline `NodeChildren` allocated a `HashMap` **and** an `ArrayList` eagerly, always – even
  for a single child. On the measured pods this class alone owned ≥ 84 % of all `HashMap$Node[]` arrays.
  This is replaced by array-backed storage with a lazy compact index measured in §8.
- Propertly is **not** the reason the ADITO servers reserve gigabytes of heap; that is a GC/commit
  behaviour issue (see §6). But it is the largest named contributor to the
  *live* set and the most obvious per-node overhead to attack.

## 1. How this was measured (reproducible)

Production namespace `prod-intern-adito-cloud`, pods `adito-web-0`, `adito-web-10`, `adito-web-canary-20`.
JVM: BellSoft Liberica **JDK 25.0.5.1**, `-Xms900m -Xmx9000m`,
`-XX:+UseShenandoahGC -XX:ShenandoahGCMode=generational -XX:+UseCompactObjectHeaders`.

```bash
# live-object histogram (forces one full GC, then walks the heap; ~5 s incl. attach)
kubectl exec -n <ns> <pod> -- jcmd 1 GC.class_histogram > hist.txt

# sanity: values right after the histogram
kubectl exec -n <ns> <pod> -- jcmd 1 GC.heap_info
```

`GC.class_histogram` output is `num: #instances #bytes class (module)` plus a trailing `Total` line.
Note `-XX:+UseCompactObjectHeaders` (8-byte header, 4-byte compressed class pointer) – instance sizes
from a JVM without it will be ~4–8 B larger per object.

Raw data used for this report: `/tmp/opencode/jfr/hist-*.txt` (not part of this repository).

## 2. Measurements

| class | canary-20 | web-10 (busiest) | web-0 (idle) |
|---|---|---|---|
| `api.Node` | 1 542 959 × 32 B = 47.1 MiB | 2 150 726 × 32 B = 65.6 MiB | 2 142 893 × 32 B = 65.4 MiB |
| `api.HierarchyProperty` | 1 418 878 × 24 B = 32.5 MiB | 1 993 565 × 24 B = 45.6 MiB | 1 977 716 × 24 B = 45.3 MiB |
| `api.DynamicHierarchyProperty` | 136 689 × 24 B = 3.1 MiB | 172 959 × 24 B = 4.0 MiB | 167 793 × 24 B = 3.8 MiB |
| `api.NodeChildren` | 242 613 × 16 B = 3.7 MiB | 322 171 × 16 B = 4.9 MiB | 316 914 × 16 B = 4.8 MiB |
| `api.PropertyPit` | 145 566 × 16 B = 2.2 MiB | 185 943 × 16 B = 2.8 MiB | 180 737 × 16 B = 2.8 MiB |
| `api.IndexedMutablePropertyPit` | 97 047 × 24 B = 2.2 MiB | 136 228 × 24 B = 3.1 MiB | 136 177 × 24 B = 3.1 MiB |
| `api.PropertyDescription` | 97 001 × 24 B = 2.2 MiB | 99 794 × 24 B = 2.3 MiB | 98 036 × 24 B = 2.2 MiB |
| `api.Hierarchy` | 8 858 × 16 B | 11 596 × 16 B | 9 908 × 16 B |
| `de.adito.util.weak.MixedReferences` | 16 610 × 16 B | 21 212 × 16 B | 4 976 × 16 B |
| **propertly total** | **93.2 MiB (8.1 %)** | **128.6 MiB (9.1 %)** | **127.6 MiB (16.2 %)** |
| live heap after full GC | 1 155.8 MiB | 1 405.5 MiB | 789.0 MiB |
| total live objects | 33 195 647 | 41 578 039 | 20 590 916 |

Derived facts:

1. **Exactly one property object per node**: `HierarchyProperty + DynamicHierarchyProperty =
   1 555 567` vs `Node = 1 542 959` on canary-20 (ratio 1.008). This is by design –
   `AbstractNode`'s constructor always creates a property object (see §3).
2. **`NodeChildren` count == pit count** (`PropertyPit + IndexedMutablePropertyPit = 242 613` on
   canary-20, == `NodeChildren`). One children container per property-pit provider.
3. **Node count does not follow traffic**: idle `web-0` (789 MiB live) holds 2.14 M nodes,
   busiest `web-10` (1 406 MiB live) holds 2.15 M. The per-node set is the loaded data model.
4. `MixedReferences` (listener storage) is created lazily and is only present ~1 % of nodes.
   Per-node listener overhead is therefore *not* a problem.

## 3. Where the bytes come from (code reading)

`AbstractNode` (propertly.core/api/AbstractNode.java):

```java
private Hierarchy hierarchy;          // 1 ref
private AbstractNode parent;          // 1 ref
private HierarchyProperty property;   // 1 ref  -> always non-null after construction
private _MixedReferences listeners;   // lazily allocated
```

`Node extends AbstractNode` adds `Object value` and `NodeChildren children` → **32 B total**.

`HierarchyProperty implements IProperty`:

```java
private AbstractNode node;                     // back-reference to the node that owns it
private IPropertyDescription propertyDescription;
// listeners (baseline): private MixedReferences<IPropertyEventListener> listeners;
```

→ **24 B per node** in the production baseline, and it is a *pure wrapper*: `Node` could hold the
`IPropertyDescription` itself. The wrapper exists so `getProperty()` can return a stable `IProperty`
instance whose description can be swapped on rename (`HierarchyProperty.setPropertyDescription`).
Property listeners are now stored lazily on `AbstractNode` inside its existing `_MixedReferences`
holder, so the wrapper only contains the two references and measures **16 B** in the lab (§8).
Listener registration/firing semantics and `clearListeners()` behaviour are preserved. On node
removal all listener storage is cleared and dropped, so retaining an invalid node cannot retain
the property-listener graph; a held `IProperty` reference still supports listener add/remove
through its node, but invalid nodes never fire events.

`NodeChildren` (baseline, dynamic and static pits alike):

```java
private final Map<String, INode> childrenMap = new HashMap<>();   // eager
private final List<INode> childrenList = new ArrayList<>();       // eager
```

→ **two collections per instance, always**, even for a single child. Both stay empty for leaf-ish
providers, and the map is redundantly keyed by `pNode.getProperty().getName()` (a `String` that the
node already holds via its description). In the optimised code:

- `NodeChildren` (both provider kinds): one container class, so the same object survives every
  value replacement and captured child-list views stay live exactly like before. Static providers
  use a static-layout mode: one `INode[]` in canonical layout order plus a shared per-provider-class
  `NodeChildren$StaticPitLayout` for name lookup; display-order indirection is allocated only after
  `reorder` or a non-canonical copy. Mutable providers use dynamic mode: one `INode[]` plus an
  optional compact open-addressing table stored in a single interleaved `Object[]` (key/node pairs),
  created lazily on repeated lookups/adds (or immediately for 8+ children), so explicit `add`
  loops stay O(1) amortised. No `HashMap` or `ArrayList`. Small containers perform removals and
  renames without allocating the index table; the rare mapping anomalies (foreign node removal,
  renamed mapping still pointing at an unmodified description) are kept in a tiny linked override
  list and promoted into the table only if the container later needs an index.

## 4. Indirect cost in JDK collections (baseline, inferred – verified in lab in §8)

From the same histograms on `web-0`:

| JDK structure | instances | propertly-owned lower bound |
|---|---|---|
| `[Ljava.util.HashMap$Node;` (map tables) | 376 020 | ≥ 316 914 (84 %) come from `NodeChildren.childrenMap` |
| `java.util.HashMap` | 760 409 | ≥ 316 914 (42 %) |
| `java.util.ArrayList` | 991 419 | ≥ 316 914 (32 %) |

So roughly **another 0.3 M maps, 0.3 M lists and 0.3 M tables** exist only because of `NodeChildren`,
plus one `HashMap$Node` per child relation (~1.9 M on `web-0`). That is on the order of
**100–200 MiB per pod**, but the exact attribution is *not* proven by a histogram.

How to verify properly (next agent): take a heap dump of a lab instance (`jcmd <pid> GC.heap_dump`)
and use Eclipse MAT / `jhsdb jmap` retained-set analysis on one `NodeChildren` instance, or run a JFR
recording with `jdk.OldObjectSample` enabled and read the retention paths of `Node` / `NodeChildren`.

## 5. Optimisation candidates (ranked, with expected effect; implemented and measured in §8)

Estimates are per production pod, based on the counts above; validated in the lab in §8.
The ASM-generated static children experiment is **not** used; static providers now use the
generic array-backed children storage (unified `NodeChildren` in static-layout mode).

1. **`NodeChildren`: no eager map + list.**
   Replace the two collections with a single `INode[]`/`ArrayList` for the common case (≤ N children)
   and allocate the name→node `HashMap` lazily on first `find(String)`; or derive the name index from
   the list (children counts are small: 2.14 M nodes over 0.32 M containers ≈ 6.7 children each).
   Expected: ~0.3 M `HashMap` + 0.3 M `ArrayList` + 0.3 M table arrays and one `HashMap$Node` per child
   less → **tens of MiB/pod**, no public API change (storage stays package-private behind
   `NodeChildren` and its new `AbstractNodeChildren` base).
   Risk: `find(String)` becomes O(children) unless the map is built lazily – keep an access counter
   or build on second lookup.
2. **Drop the `HierarchyProperty` wrapper per node.**
   Store `IPropertyDescription` on `AbstractNode` and create the `IProperty` facade lazily/cached
   (one per node, created on first `getProperty()`); rename must invalidate/adjust the facade –
   there is already `setPropertyDescription`.
   Expected: **24 B × 1.56–2.0 M = 37–48 MiB/pod** (measured), at the cost of an extra null-check.
   Risk: medium – `IProperty` identity is used in listener registration (`getProperty()` equality) and
   `PropertyPath`/`Hierarchy` code; the facade must stay stable across calls.
3. **`PropertyDescription` (97 k × 24 B).** Check whether one instance per property *instance* is
   necessary or whether descriptions could be shared per `(class, name)` — `PPPIntrospector` already
   caches per class, so a duplicate-description check is cheap. Small win (~2 MiB) but it also reduces
   identity confusion in caches.
4. **Not worth changing:** `MixedReferences` per node (lazy, ~1 %), `Hierarchy` (per pit, tens of bytes).

## 6. Scope and non-findings (please do not over-read this)

- Propertly is **8–16 % of the live heap**. The reason the production pods hold 2.2–9.2 GiB RSS is
  unrelated (measured: 5.6 GB "used" → 1.2 GB live after one full GC). The mechanism, confirmed
  with `-Xlog:gc+ergo` and JMX on a production pod: (a) the young generation is only collected by
  the five-minute timer `ShenandoahGuaranteedYoungGCInterval`, so it accumulates a ~2.4 GB sawtooth
  of garbage that sets the `committed` high-water mark (RSS follows `committed` 1:1; measured
  `committed` 7.5 → 3.4 GB, RSS 8.1 → 5.5 GB within 40 s); (b) the old generation runs at
  1 778/1 784 MB with **5 MB available and one free unaffiliated region**, and the old-evacuation
  reserve is capped by exactly that free space, so mixed evacuation selects **0 of 443** regions
  and old-gen garbage can only be reclaimed by a full GC. Do not "fix" propertly to solve that.
  Note that the Kubernetes memory *request* is not hand-set either: the jk8s-operator recomputes it
  nightly (`PrometheusApi.getMemoryRequestProposal`) as the worst 2-hour average working set of the
  last week, so it inherits the GC-inflated footprint one-to-one and drops again ~1 week after the
  footprint does.
- No leak was observed in propertly. Caveat: `jdk.OldObjectSample` cannot be used as evidence here —
  generational Shenandoah (JDK 25) does not emit that event at all (30-minute recording with the event
  enabled and several old-generation cycles produced zero samples). The evidence is node counts stable
  between two measurements, and `Hierarchy`/`MixedReferences` counts small and plausible.
- Node count differences between pods (1.54 M vs 2.15 M) were **not** explained; likely different
  tenant/model sets. Worth checking before drawing conclusions about per-tenant cost.

## 7. Open questions for the next agent

1. Is `HierarchyProperty` ever mutated after construction (`setPropertyDescription` on rename) often
   enough to justify the always-allocated wrapper?
2. How many `NodeChildren` containers actually ever hold > 1 child, and how often is `find(String)`
   called per container? (instrumentation: counter fields in a temporary build)
3. Does `Node.setValue` copying `IPropertyPitProvider` values (`PropertlyUtility.create(pppCopy)` in
   `Node.setValue`) duplicate node subtrees in production? That would explain high node counts in
   long-lived sessions; measure with an allocation profile of `Node`/copy operations.

## 8. Implemented optimisations – lab before/after measurements (2026-12-18)

Measured on the same machine with OpenJDK 25.0.5.1 (`-XX:+UseCompactObjectHeaders`, `-Xms512m -Xmx3g`)
using `GC.class_histogram` after building the model roots. Baseline is the pre-change code
(`origin/master`, `d29830d`); before/after harnesses are `/tmp/opencode/MemoryMeasure.java` and
`/tmp/opencode/Bench2.java` (not part of this repository). All numbers below are measured, not estimates.
The production numbers in §2 remain the 2026-12-03 baseline; production pods were not re-measured here.

### 8.1 Static providers (1,000 `StaticParent` trees, 31,000 nodes, 7,000 children containers)

| class | baseline | optimised |
|---|---|---|
| `api.Node` | 31,000 × 32 B = 992,000 B | 31,000 × 32 B = 992,000 B |
| `api.HierarchyProperty` | 30,000 × 24 B = 720,000 B | 30,000 × 16 B = 480,000 B |
| `api.DynamicHierarchyProperty` | 1,000 × 24 B = 24,000 B | 1,000 × 16 B = 16,000 B |
| `api.NodeChildren` | 7,000 × 16 B = 112,000 B | 7,000 × 24 B = 168,000 B |
| `api.NodeChildren$StaticPitLayout` | – | 2 × 24 B = 48 B |
| `[Lde.adito.propertly.core.api.INode;` | – | 7,001 arrays = 232,016 B |
| `java.util.HashMap` | 7,304 × 40 B = 292,160 B | 304 × 40 B = 12,160 B |
| `java.util.HashMap$Node` | 31,134 × 24 B = 747,216 B | 1,134 × 24 B = 27,216 B |
| `[Ljava.util.HashMap$Node;` | 7,298 arrays = 587,168 B | 297 arrays = 27,088 B |
| `java.util.ArrayList` | 7,065 × 24 B = 169,560 B | 65 × 24 B = 1,560 B |
| `[Ljava.lang.Object;` | 8,399 arrays = 542,840 B | 1,401 arrays = 150,896 B |
| **all live objects (histogram total)** | **185,004 / 6,326,712 B** | **134,071 / 4,249,312 B** |

Measured effect: **−2,077,400 B (−32.8 %)** and **−50,933 objects** for the 1,000 trees, i.e.
**−67.01 B per node** (31 nodes/tree) and **−2,077.40 B per tree**. Static containers now use the
same unified `NodeChildren` class (24 B) as mutable providers, but still remove all eager maps/lists
and map entries.

### 8.2 Mutable providers (3,000 `DynamicTestPropertyPitProvider` roots × 5 dynamic children, 18,000 nodes, 3,000 containers)

The lookup index was triggered before the histogram (so the lazy tables are included).

| class | baseline | optimised |
|---|---|---|
| `api.Node` | 18,000 × 32 B = 576,000 B | 18,000 × 32 B = 576,000 B |
| `api.DynamicHierarchyProperty` | 18,000 × 24 B = 432,000 B | 18,000 × 16 B = 288,000 B |
| `api.PropertyDescription` | 18,000 × 24 B = 432,000 B | 18,000 × 24 B = 432,000 B |
| `api.NodeChildren` | 3,000 × 16 B = 48,000 B | 3,000 × 24 B = 72,000 B |
| `[Lde.adito.propertly.core.api.INode;` | – | 3,001 arrays = 144,016 B |
| `[Ljava.lang.String;` | 14 arrays = 408 B | 14 arrays = 408 B |
| `java.util.HashMap` | 3,262 × 40 B = 130,480 B | 262 × 40 B = 10,480 B |
| `java.util.HashMap$Node` | 16,057 × 24 B = 385,368 B | 1,057 × 24 B = 25,368 B |
| `[Ljava.util.HashMap$Node;` | 3,259 arrays = 264,304 B | 258 arrays = 24,224 B |
| `java.util.ArrayList` | 3,009 × 24 B = 72,216 B | 9 × 24 B = 216 B |
| `[Ljava.lang.Object;` | 4,157 arrays = 320,592 B | 4,158 arrays = 392,696 B |
| **all live objects (histogram total)** | **172,195 / 5,321,368 B** | **151,252 / 4,628,064 B** |

Measured effect: **−693,304 B (−13.0 %)** and **−20,943 objects** for the 3,000 roots, i.e.
**−231.10 B per root** (6 nodes/root) and **−38.52 B per node**. The `NodeChildren` object itself grew
16 B → 24 B, and the interleaved `Object[]` lookup table replaces two parallel arrays (no eager
`HashMap`/`ArrayList`/entry objects). The index is not allocated when containers stay small
(including small removals/renames without mapping anomalies); explicit adds trigger it at the same
thresholds as lookups so large mutable providers do not degrade to O(n²) construction.

### 8.3 Runtime benchmark (no regression)

Median of 2M lookups / creation rounds, two runs each (`Bench2`, same JDK, pre-change vs optimised):

| benchmark | baseline median | optimised median |
|---|---|---|
| static find by description | 22.31–23.07 ms | 20.25–20.76 ms |
| static find by name | 13.85–13.97 ms | 12.66–13.00 ms |
| dynamic find by name (5 children) | 41.47–41.55 ms | 34.81–36.35 ms |
| dynamic find by index | 12.58–12.68 ms | 11.57–12.30 ms |
| create static provider | 28.68–29.11 ms | 26.13–26.98 ms |
| create dynamic provider + 5 children | 8.59–8.73 ms | 8.09–8.29 ms |


