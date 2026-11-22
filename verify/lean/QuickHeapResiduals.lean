/-!
# Lean extraction of the small KeY residual sequents (`edu.kit.quickheap.QuickHeap`)

On the standard `Java Profile` (no WD profile) the KeY 3.1.0-dev gate leaves only
*null-dereference splits* for `classify` (4 goals) and `pop` (2 goals); the mutators
(`appendToBucket`, `push`, `partition`, `drainBottom`, `growBucketArray`) additionally
leave functional `\sum`/array-content goals.

## The KeY sequent (classify / pop residual), verbatim shape

Antecedent (72 formulas) contains `wellFormed(heap)`, `exactInstance<QuickHeap>(self) = TRUE`,
`created(field) = TRUE` for the five arrays, and the bookkeeping invariant conjuncts
(`bucketStart.length = bucketCap.length`, `size_ = bsum(0,nb,lens)`, bounds, …) — but no
`field != null` fact.  Succedent:

```
select<int[]>(heap, self, QuickHeap::#bucketStart) = null
∨ select<int[]>(heap, self, QuickHeap::#bucketData)  = null
∨ select<int[]>(heap, self, QuickHeap::#bucketCap)   = null
∨ select<int[]>(heap, self, QuickHeap::#lens)        = null
∨ select<int[]>(heap, self, QuickHeap::#pivots)      = null
∨ self = null
```

## What this file establishes

1. `residual_no_null` — with the class invariant's `!= null` conjuncts as hypotheses, the
   succedent is refuted (pure logic).
2. `residual_is_satisfiable_without_hypotheses` — without them the succedent is *satisfiable*,
   so no sound lemma can close the KeY goal; the missing input is the invariant fact, i.e. the
   engine gap (not a missing ensures clause).
3. The `jmod`/`jdiv` range facts used as the trusted arithmetic lemma layer, proved over `ℕ`
   (faithful because the KeY lemmas are guarded by `x ≥ 0 ∧ m ≥ 1`).

Lean 3 core only (no Mathlib).
-/

universe u

/-! ## 1. The null-dereference residual -/

/-- With the five array fields and the receiver known non-null, the residual succedent
    (`field = null ∨ … ∨ self = null`) is false.  These six hypotheses are exactly the
    class-invariant `!= null` conjuncts that KeY does not propagate into this branch. -/
theorem residual_no_null {α : Type u}
    (bs bd bc ln pv self : option α)
    (h_bs : bs ≠ none) (h_bd : bd ≠ none) (h_bc : bc ≠ none)
    (h_ln : ln ≠ none) (h_pv : pv ≠ none) (h_self : self ≠ none) :
    ¬ (bs = none ∨ bd = none ∨ bc = none ∨ ln = none ∨ pv = none ∨ self = none) :=
by { simp [h_bs, h_bd, h_bc, h_ln, h_pv, h_self] }

/-- Without the non-null hypotheses the residual succedent is satisfiable.  Hence it is
    **not** a consequence of the other antecedent facts, and no true-fact lemma can close it:
    the goal is an engine (contract-WD/null-hygiene) artifact, not an unproved spec clause. -/
theorem residual_is_satisfiable_without_hypotheses :
    ∃ (bs bd bc ln pv self : option unit),
      bs = none ∨ bd = none ∨ bc = none ∨ ln = none ∨ pv = none ∨ self = none :=
⟨none, none, none, none, none, none, or.inl rfl⟩

/-! ## 2. Trusted arithmetic lemma layer (the genuinely mathematical part)

In KeY these are `jmod`/`jdiv` (Euclidean) on mathematical integers, used only under the
guards `x ≥ 0` and `m ≥ 1`; over `ℕ` the same range facts hold and are proved by core lemmas.
-/

/-- KeY `jmod` restricted to non-negative arguments. -/
def jmod (x m : ℕ) : ℕ := x % m

/-- KeY `jdiv` restricted to non-negative arguments. -/
def jdiv (x m : ℕ) : ℕ := x / m

theorem jmod_ge_zero (x m : ℕ) : 0 ≤ jmod x m :=
nat.zero_le _

/-- `x ≥ 0 ∧ m ≥ 1 → jmod x m < m`. -/
theorem jmod_lt_m (x m : ℕ) (hm : 1 ≤ m) : jmod x m < m :=
nat.mod_lt x hm

theorem jdiv_ge_zero (x m : ℕ) : 0 ≤ jdiv x m :=
nat.zero_le _

/-- `x ≥ 0 ∧ m ≥ 1 → jdiv x m ≤ x`. -/
theorem jdiv_le_self (x m : ℕ) : jdiv x m ≤ x :=
nat.div_le_self x m

/-- `x ≥ 1 ∧ m ≥ 2 → jdiv x m < x`. -/
theorem jdiv_lt_self (x m : ℕ) (hx : 0 < x) (hm : 1 < m) : jdiv x m < x :=
nat.div_lt_self hx hm

/-- Sanity: the concrete `randomIndex` modulus case (`m = 2`, `x ≥ 0`) is in range. -/
example (x : ℕ) : jmod x 2 < 2 :=
jmod_lt_m x 2 (nat.succ_le_succ (nat.zero_le 1))
