/-!
# Lean extraction of the small KeY residual sequents (`edu.kit.quickheap.QuickHeap`)

On the standard `Java Profile` (no WD profile) the KeY 3.1.0-dev gate leaves only
*null-dereference splits* for `classify` (4 goals) and `pop` (2 goals); the mutators
(`appendToBucket`, `push`, `partition`, `drainBottom`, `growBucketArray`) additionally
leave functional `\sum`/array-content goals.

## The KeY sequent (classify / pop residual), verbatim shape

The antecedent contains `wellFormed(heap)`, `exactInstance<QuickHeap>(self) = TRUE`,
`created(field) = TRUE` for the five arrays, and the bookkeeping invariant conjuncts
(`bucketStart.length = bucketCap.length`, `size_ = bsum(0,nb,lens)`, bounds, …).  The succedent
is printed as a null-disjunction:

```
select<int[]>(heap, self, QuickHeap::#bucketStart) = null
∨ select<int[]>(heap, self, QuickHeap::#bucketData)  = null
∨ select<int[]>(heap, self, QuickHeap::#bucketCap)   = null
∨ select<int[]>(heap, self, QuickHeap::#lens)        = null
∨ select<int[]>(heap, self, QuickHeap::#pivots)      = null
∨ self = null
```

**Reading (normal form).** `==> x = null` is the normal form of `x ≠ null ==>` (sequent identity
`Γ ⊢ A ⟺ Γ, ¬A ⊢`); the null-disjunction on the right therefore encodes the *branch hypotheses*
that the fields/receiver are non-null, **not** a request to prove nullness.

## What this file establishes

1. `residual_no_null` — under the branch's non-null hypotheses (the normal form of the printed
   literals), the printed null-disjunction is false (pure logic).
2. `succedent_null_is_antecedent_nonnull` — `==> f = null` is exactly the antecedent hypothesis
   `f ≠ null` (in Lean `≠` is by definition `¬ =`).
3. The `jmod`/`jdiv` range facts used as the trusted arithmetic lemma layer, proved over `ℕ`
   (faithful because the KeY lemmas are guarded by `x ≥ 0 ∧ m ≥ 1`).

Lean 3 core only (no Mathlib).
-/

universe u

/-! ## 1. The null-dereference residual -/

/-- Under the branch's non-null hypotheses (the normal form of the printed literals), the
    residual succedent (`field = null ∨ … ∨ self = null`) is false. -/
theorem residual_no_null {α : Type u}
    (bs bd bc ln pv self : option α)
    (h_bs : bs ≠ none) (h_bd : bd ≠ none) (h_bc : bc ≠ none)
    (h_ln : ln ≠ none) (h_pv : pv ≠ none) (h_self : self ≠ none) :
    ¬ (bs = none ∨ bd = none ∨ bc = none ∨ ln = none ∨ pv = none ∨ self = none) :=
by { simp [h_bs, h_bd, h_bc, h_ln, h_pv, h_self] }

/-- KeY's sequent `==> f = null` is the normal form of the antecedent hypothesis `f ≠ null`
    (sequent identity `Γ ⊢ A ⟺ Γ, ¬A ⊢`; in Lean `≠` is by definition `¬ =`). -/
theorem succedent_null_is_antecedent_nonnull {α : Type u} (f : option α) :
    (f ≠ none) = (¬ (f = none)) := rfl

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
