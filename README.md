<div align="center">
  <img src="assets/logo.png" alt="ANVYRX Logo" width="140" />
  <h1>ANVYRX (Chess Engine v3)</h1>
  <p><strong>A 64-bit bitboard + AVX-512/AVX2 SIMD NNUE Java UCI chess engine — rated 3,578 ± 28 CCRL Ordo (10+0.1) and 3,529 ± 27 (8+0.08) across 240 games against 3,425–3,632 anchors.</strong></p>
  <p>
    <img src="https://img.shields.io/badge/Language-Java%2021%2B-orange?style=flat-square" alt="Language" />
    <img src="https://img.shields.io/badge/Protocol-UCI-blue?style=flat-square" alt="Protocol" />
    <img src="https://img.shields.io/badge/NNUE-(16%C3%97768%E2%86%922048)%C3%972%20Pairwise%E2%86%928-purple?style=flat-square" alt="NNUE" />
    <img src="https://img.shields.io/badge/CCRL%20Ordo-3578%20%C2%B1%2028%20Elo-brightgreen?style=flat-square" alt="Rating" />
    <img src="https://img.shields.io/badge/License-MIT-lightgrey?style=flat-square" alt="License" />
  </p>
</div>

---

## About the Engine

**ANVYRX (Chess Engine v3)** (formerly *Chess v3*, branded as **ANVYRX v3.4.1**) is a 100% original pure-Java chess engine by Anirudh—combining a 64-bit bitboard & magic-slider core, lockless 4-way cache-line cluster Transposition Table, a Stage 4 **NNUE (`(16 KB × 768 → 2048)×2 Pairwise → 8` with merged Input Factorizer)** trained from scratch on **5.0 billion positions** with Bullet CUDA, deep selective search with correction history, triple singular extension, and SPSA-tuned pruning.

### How ANVYRX Thinks

1. **Zero-Allocation 64-Bit Bitboards & Magic Sliders**
   Uses 64-bit `long` piece/occupancy bitboards, precomputed magic sliding attack tables (`Attacks.java`), incremental Zobrist + pawn/non-pawn hashes, and 32-bit packed `int` moves.

2. **Quantized `16 KB × 2048` Pairwise NNUE (`anvyrx.nnue`)**
   - Trained from scratch via **Bullet CUDA** on **5.0B positions** (`50 superbatches`) from the open `hydray_v11` dataset using `0.75 * eval + 0.25 * WDL` loss (`int16` factorizer-merged feature transformer, `int16`/`int32` output buckets).
   - Evaluates with **16 horizontally mirrored king buckets**, zero-copy Null Move accumulator pointers, lazy **Finny-table** accumulator materialization, **8 material output buckets**, and auto-detected **`NnueVector` AVX-512/AVX2 SIMD** (`--add-modules jdk.incubator.vector`) or scalar fallback, plus endgame material and 50-move rule scaling.

3. **4-Way Cache-Line TT, Staged Selective Search & SPSA Pruning**
   Single-array interleaved **4-way 64-byte cache-line Transposition Table** (`TranspositionTable.java`), staged `MovePicker`, `Pawn + Non-Pawn + Continuation Correction History`, `ttPv` & `cutNode` TT tracking, **1024-scale fractional LMR** with depth-scaled bad-capture reductions, QSearch TT probing/storing, `ProbCut`, `Double/Triple/Negative Singular Extensions + Multi-Cut`, CutNode / shallow-TT `IIR`, NMP endgame verification, `RFP`, `Razoring`, `Futility/LMP/SEE` pruning, and adaptive Blitz clock management.

4. **Lazy SMP & Polyglot Opening Book**
   Supports multi-threaded `Threads` Lazy SMP search (`1–16` threads) with shared lockless TT (`Hash` up to `2048 MB`) and optional Polyglot `.bin` book probing (`OwnBook` / `BookFile`).

---

## Verified Playing Strength (**ANVYRX v3.4.1**)

Tested in a **240-game strong-anchor gauntlet** (`8moves_v3.pgn`, `10s + 0.1s` increment via `fastchess` and `Ordo`, `Hash=64`, `Threads=1`) against 3,425–3,632 CCRL Blitz anchors—with **0 crashes, 0 timeouts, and 0 illegal moves**:

| Opponent | Pinned CCRL Anchor | ANVYRX v3.4.1 Score |
| :--- | :---: | :---: |
| **Ethereal 12.75** | 3425 | **47.5 / 60** (79.2%) |
| **Koivisto 7.0** | 3530 | **34.5 / 60** (57.5%) |
| **Koivisto 8.0** | 3592 | **26.5 / 60** (44.2%) |
| **Koivisto 9.0** | 3632 | **22.5 / 60** (37.5%) |

* **Overall Anchored Rating (`10+0.1`, 240 games):** **`3,578 ± 28` Ordo Elo** (`131.0 / 240`, `54.6%` vs. 3425–3632 field; avg depth `16.09`, `242.5 ms`/move)
* **Faster Blitz Check (`8+0.08`, 240 games):** **`3,529 ± 27` Ordo Elo** (`114.5 / 240`, `47.7%`, avg depth `15.53`)
* **Repeating Time Control (`40/8` repeating, 40 games):** **`26.5 / 40`** (`66.2%`, `77.5%` vs `Ethereal 12.75`, `55.0%` vs `Koivisto 7.0`, `0` time losses)
* **Lazy SMP (`Threads=4` vs `1` at `4+0.05`, 40 games):** **`+98.07 ± 48.95` Elo** (`25.5 / 40`, `63.75%`, `100.0%` LOS, `0` crashes/timeouts)
* **Previous Milestones:** `v3.3` (`3,517.4` / `3,519.2`), `v3.2` (`3,418.7` strong anchors / `3,474.3` all-6 pool), `v3.1` (`3,441.4`), `v3.0` (`3,215`).

---

## Easy Setup (Windows, Mac & Linux)

No Java installation and no manual JVM flags needed—the portable bundles include a trimmed SIMD runtime with `anvyrx.nnue` embedded directly.

1. **Download** the full-speed SIMD bundle for your OS from [**Releases**](../../releases):
   - **Windows:** `anvyrx-windows-x64.zip` -> extract and select `anvyrx-windows-x64\anvyrx.exe`
   - **Linux (x64):** `anvyrx-linux-x64.tar.gz` -> extract and select `anvyrx-linux-x64/bin/anvyrx`
   - **Mac (Apple Silicon):** `anvyrx-macos-arm64.tar.gz` -> extract and point to `anvyrx-macos-arm64.app/Contents/MacOS/anvyrx`
   - *(Or run `java --add-modules jdk.incubator.vector -jar anvyrx.jar` on OpenJDK 21+. Avoid the `*-scalar-*` native fallback binaries for strength testing, as they exclude `NnueVector` SIMD.)*
2. **Add to your chess GUI / tester** (**En Croissant**, **Arena**, **CuteChess**, **BanksiaGUI**, **fastchess**):
   - Open **Engines** -> **Add Engine** -> select the extracted `anvyrx` executable.
   - Start playing or running matches.

---

## Supported UCI Options

| Option | Type | Default | Notes |
| :--- | :--- | :--- | :--- |
| `Hash` | spin (1–2048 MB) | `64` | Lockless 128-bit TT size |
| `Threads` | spin (1–16) | `1` | Lazy SMP worker count |
| `EvalFile` | string | `anvyrx.nnue` | Load custom `CV3N` NNUE weights |
| `UseNNUE` | check | `true` | Toggle NNUE vs. Classical PeSTO fallback |
| `OwnBook` / `BookFile` | check / string | `false` / `""` | Enable and point to Polyglot `.bin` book |
| `Clear Hash` | button | — | Clear TT and search heuristics |

---

## Planned Future Improvements (`3,600+` Target)
- Search branching-factor upgrades (`CaptureHistory`, multi-feature `CorrHist`, sharper late-depth pruning).
- Faster/stronger Stage 5 NNUE (`HL=1536` Pairwise) trained on extended Bullet CUDA epochs.

---

## Project Structure

```text
src/
 ├── Main.java               # Program entry point & optional CLI tune parameters
 ├── Uci.java                # UCI protocol, options, book probe & clock management
 ├── Board.java              # 64-bit bitboard representation, incremental keys & history
 ├── Attacks.java            # Magic sliding tables & attack bitboards
 ├── Zobrist.java            # 64-bit SplitMix64 Zobrist, pawn & non-pawn hashing
 ├── Move.java               # 32-bit bit-packed move encoding
 ├── MoveGenerator.java      # Bulk legal/pseudo-legal move generation & make/unmake
 ├── TranspositionTable.java # Lockless 4-way cache-line cluster hash table
 ├── Nnue.java               # (16x768->2048)x2 Pairwise->8 NNUE with Finny tables
 ├── NnueKernel.java         # NNUE vector/scalar backend abstraction
 ├── NnueVector.java         # AVX-512/AVX2 jdk.incubator.vector SIMD kernel
 ├── Evaluator.java          # Classical PeSTO + positional fallback evaluator
 ├── OpeningBook.java        # Polyglot (.bin) opening book reader
 ├── Search.java             # Lazy SMP, Staged MovePicker, ContHist, CorrHist, ProbCut, Singular & SPSA margins
 └── Perft.java              # Move-generation verifier
anvyrx.nnue                  # Quantized Stage 4 Pairwise NNUE weights (~48 MB)
```

---

## License

Licensed under the [MIT License](LICENSE).
