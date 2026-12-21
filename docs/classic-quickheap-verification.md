# `ClassicQuickHeap`: specification and KeY proof report

`edu.kit.quickheap.ClassicQuickHeap` is a min-order QuickHeap over `int` keys in the original
layout of Navarro &amp; Paredes (*Algorithmica* 57:585–620, 2010). **Every one of its 24 contracts is
proved closed by KeY 3.1.0-dev** (the in-repo `key-cli`) with KeY's standard rule base: no user
taclets, no axioms, and no `assume` statements. Integer arithmetic is Java's real semantics
(`intRules:javaSemantics`, 32/64-bit wrap-around), so the contracts hold for the code as the JVM
runs it, overflow included. The gate rows are the `classic-*` rows of
[`verify/contracts.list`](../verify/contracts.list). This report explains what is specified, why
the specification is shaped the way it is, and how the proofs were made to close.

## 1. Functional guarantee

The abstract state is the ghost sequence `elems`: the live elements in array order.

| Method | Contract (abridged) |
|--------|---------------------|
| `ClassicQuickHeap()`, `ClassicQuickHeap(long)` | `elems == \seq_empty` |
| `size()` | `\result == elems.length` |
| `isEmpty()` | `\result <==> elems.length == 0` |
| `push(int x)` | `requires elems.length < Integer.MAX_VALUE / 4;` `ensures \dl_seqPerm(elems, \seq_concat(\old(elems), \seq_singleton(x)))` |
| `pop()` (empty) | `exceptional_behavior`: `requires elems.length == 0;` `signals_only IllegalArgumentException;` `signals (IllegalArgumentException e) elems == \old(elems)` |
| `pop()` | `requires elems.length > 0;` `ensures \dl_seqPerm(\old(elems), \seq_concat(\seq_singleton(\result), elems))` and `ensures (\forall int i; 0 <= i < elems.length; \result <= (\bigint) elems[i])` |

Together, these say the structure behaves like a priority queue on a multiset:
- `push` adds exactly `x`.
- `pop` removes exactly one occurrence of the returned value, and that value is a minimum of what
  was stored.

Every public method also preserves the class invariant (all methods are non-`helper` unless noted
below), and every frame is exact: no method uses `assignable \everything`.

## 2. Layout and class invariant

The live elements are `a[first..last)`. A stack of pivot positions `s[0..ns)` records where
earlier partitions left their pivots. `s[0]` is the rightmost pivot and `s[ns-1]` the leftmost.

| Conjunct | Meaning |
|----------|---------|
| `a != null && s != null && a != s` | two distinct arrays |
| `0 <= first <= last <= a.length` | live region in bounds |
| `s.length == a.length && 0 <= ns <= last - first` | pivot stack fits |
| `\forall k < ns; first <= s[k] < last` | pivots point into the live region |
| `\forall k < l < ns; s[l] + (l - k) <= s[k]` | positions strictly decrease, with gap `l - k` (pairwise, so no induction is needed) |
| `\forall k < ns, i in [first, last); (i < s[k] ==> a[i] <= a[s[k]]) && (s[k] < i ==> a[s[k]] <= a[i])` | every pivot separates the live elements |
| `elems.length == last - first && \forall q; (\bigint) elems[q-first] == a[q] && elems[q-first] == a[q]` | coupling of the ghost contents to the array (both forms; see §4.3) |
| `accessible \inv: a, a[*], s, s[*], first, last, ns, elems` | dependency contract (proved: `classic-inv-accessible`) |

## 3. Algorithm and proof decomposition

**`pop`** runs incremental quickselect. While no pivot sits at `first`, it:
1. partitions the bottom segment `a[first..hi)` (`hi = s[ns-1]`, or `last` if the stack is empty)
   around a random element;
2. pushes the pivot's final position.

Once a pivot sits at `first`, that element is a minimum, and `removeMin` takes it out by advancing
`first`.

**`push`** appends `x`, then moves it left past every larger pivot. Each such pivot moves one cell
to the right (two swaps).

The methods split into one of three roles:

| Role | Methods |
|------|---------|
| public API | constructors, `size`, `isEmpty`, `push`, `pop` |
| code with local specs (`helper` where the invariant is temporarily broken) | `sift`, `siftStep` (push loop and body), `partition`, `lomuto` (Lomuto scan), `removeMin`, `pushPivot`, `grow`, `swap`, `randomIndex` |
| **verification lemmas** (empty body, `assignable \strictly_nothing`) | `pivotFacts`, `contentsAsSeq`, `orderAt`, `pivotsDistinct`, `siftDone` |
| **model predicates** (JML `model` methods with bodies) | `coupled()`, `siftInv(k, pos, x)` |

A lemma method's contract is proved like any other contract. A call to it adds its postcondition
to the caller's proof without changing the heap. It is how a proof gets a fact that KeY's
automatic quantifier instantiation does not find on its own.

## 4. Proof engineering: what made the proofs close

These are the general lessons. Each one was found from an open goal; [`verify/README.md`](../verify/README.md#classicquickheap-proof-engineering-2026-12-17)
has the goal-level evidence.

### 4.1 Keep loops away from the class invariant

The pivot-ordering invariant is a two-variable quantifier. A loop whose invariant carries it, and
whose body moves elements, leaves goals where KeY must instantiate that quantifier under an
anonymised heap. It does not manage this. The fix is to put each loop in a `helper` method with a
purely local specification, and re-establish the invariant once in straight-line code:
- `partition` = `swap`; `lomuto` (the loop, local spec over `[first, hi)`); `swap`.
- `push` = grow if full; append; `sift` (the loop).

### 4.2 Make loop steps match syntactically: model predicates

The sift loop body is `int k1 = k + 1; pos = siftStep(k, k1, pos, x); k = k1;`. The contract
of `siftStep` is `requires coupled() && siftInv(k, pos, x)` and
`ensures coupled() && siftInv(k1, \result, x)`. Passing `k1` in (instead of writing
`k + 1` in the contract) matters under Java semantics: the loop's `k + 1` is a wrapping addition
and would not be the same atom.
The loop invariant is `coupled() && siftInv(k, pos, x)`, so preserving the invariant matches atoms
rather than instantiating quantifiers. KeY unfolds the model-method bodies only where a proof needs
them (inside `siftStep`, `siftDone`, and at the call in `push`).

Without the predicates, the quantified postcondition of `siftStep` refers to the heap as
`heapAfter_siftStep`. The goal's ground terms are simplified to `anon_heap_siftStep`, which
quantifier triggers do not match. KeY's `selectOfAnon` is in rule set `semantics_blasting`, which
the automatic strategy never applies.

### 4.3 The coupling needs both a cast form and a typed form

A `\seq` holds values of sort `any`. The plain form `elems[q-first] == a[q]` is typed; KeY reads it
as `int::seqGet`. The cast form `(\bigint) elems[q-first] == a[q]` is an int-cast of `any::seqGet`.
After a method call, KeY rewrites `a[i]` in the post-heap into the **cast** form. With only the
typed form available, the two never meet. That is why `partition` was stuck on literals like
`(int) elems@after[i] >= 1 + a[s[k]]`.

The cast form alone is not enough either: it does not say that `elems[i]` is an `int`, which
`contentsAsSeq` (`elems == \seq_def ...`) needs. So the invariant states both forms.

Do **not** use `(int)` casts in specifications: in JML `(int)` on a `\bigint` value wraps modulo
2³², and goals fill with `quotient * 4294967296` terms. Use `(\bigint)`.

### 4.4 Keep `\invariant_for(this)` folded

With `CLASS_AXIOM_DELAYED`, `\invariant_for(this)` stays an atom, so identical copies close by
identity. `sift` and `siftDone` are helpers, but each *ensures* `\invariant_for(this)`. `push`
then gets the invariant from `sift` without unfolding it under another heap, the same way `pop`
gets it through its loop (`loop_invariant \invariant_for(this)`).

### 4.5 Give instantiations explicitly

Small lemmas supply the quantifier instances that the strategy misses:
- `pivotFacts`: facts about the innermost pivot.
- `orderAt(i, pos)`: the ordering at one fixed index.
- `pivotsDistinct(k)`: other pivots lie strictly on either side of pivot `k`.
- `contentsAsSeq`: the coupling as one sequence equation.

Each lemma closes in seconds, because its proof has a single heap and only a few quantifiers.

### 4.6 Freshness and frames

`grow` reallocates both arrays and ensures `\fresh(a) && \fresh(s)`. Without that,
`push`'s frame `a, a[*], s, s[*], ...` cannot absorb `sift`'s writes into the new arrays. `swap` is
the only code that moves elements, and its contract updates `elems` by `\dl_seqSwap`.

## 5. Gate rows and strategy settings

All rows use [`verify/project.key`](../verify/project.key):
- `intRules:javaSemantics`
- `NON_LIN_ARITH_DEF_OPS`
- `QUANTIFIERS_NON_SPLITTING`
- `CLASS_AXIOM_FREE`

Some rows carry a per-row override of *strategy* options only. These steer the automatic search
and cannot change the logic.

| Override | Rows |
|----------|------|
| none | constructors, `size`, `isEmpty`, `pop` (empty case), `siftStep`, `partition`, `swap`, `randomIndex`, `orderAt`, `coupled`, `siftInv`, `inv-accessible` |
| `CLASS_AXIOM_DELAYED` | `sift`, `pop` |
| `QUANTIFIERS_NON_SPLITTING_WITH_PROGS` | `siftDone`, `lomuto`, `grow`, `pivotFacts`, `pivotsDistinct`, `removeMin`, `contentsAsSeq` |
| both | `push`, `pushPivot` |

In a full parallel gate run on 2026-12-17, all 23 rows closed within the default budget
(150 000 steps, 300 s per row). The `pop` exceptional case (`classic-pop-empty`) was added
later and closes in about 2 s. The slowest rows were `partition` (114 s) and `siftStep`
(112 s). In the full gate run of 2026-12-21 (new `key-cli` build, 64 rows in parallel), all 24
rows closed on their first attempt; the slowest were `siftStep` (142 s) and `partition` (139 s).
Timings are samples and depend on the machine.

## 6. Tests

[`ClassicQuickHeapTest`](../src/test/java/edu/kit/quickheap/ClassicQuickHeapTest.java) runs:
- differential tests against `java.util.PriorityQueue` (30 seeds, 3 value domains, 20 000 steps
  each);
- a sorting test with extreme values;
- a growth-from-shifted-offset test.

These tests check the class invariant reflectively after every operation. `ClassicQuickHeap` has
100% branch coverage, as `./gradlew check` enforces for the whole production code.

## 7. What is not covered

* Integer overflow *is* modelled (`intRules:javaSemantics`). The `push` precondition
  `elems.length < Integer.MAX_VALUE / 4` is what keeps `grow`'s `2 * n + 16` from wrapping.
* Running time (the expected `O(log n)` amortised bound) is not specified.
* The trust base is KeY itself and the opaque `key-cli.jar` (see
  [`verify/README.md`](../verify/README.md#provenance-and-trust-key-cli)).
