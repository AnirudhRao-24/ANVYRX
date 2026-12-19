<div align="center">
  <img src="assets/logo.png" alt="Chess v3 Logo" width="140" />
  <h1>Chess v3</h1>
  <p><strong>A 64-bit bitboard + AVX-512/AVX2 SIMD NNUE Java UCI chess engine — rated 3,529 ± 27 CCRL Ordo across 240 games against 3,425–3,632 anchors.</strong></p>
  <p>
    <img src="https://img.shields.io/badge/Language-Java%2021%2B-orange?style=flat-square" alt="Language" />
    <img src="https://img.shields.io/badge/Protocol-UCI-blue?style=flat-square" alt="Protocol" />
    <img src="https://img.shields.io/badge/NNUE-(16%C3%97768%E2%86%922048)%C3%972%20Pairwise%E2%86%928-purple?style=flat-square" alt="NNUE" />
    <img src="https://img.shields.io/badge/CCRL%20Ordo-3529%20%C2%B1%2027%20Elo-brightgreen?style=flat-square" alt="Rating" />
    <img src="https://img.shields.io/badge/License-MIT-lightgrey?style=flat-square" alt="License" />
  </p>
</div>

---

## About the Engine

**Chess v3** is the flagship engine of the Chess Engine series by Anirudh—combining a 64-bit bitboard & magic-slider core, lockless 4-way cache-line cluster Transposition Table, a Stage 4 **NNUE (`(16 KB × 768 → 2048)×2 Pairwise → 8` with merged Input Factorizer)** trained on **5.0 billion positions** with Bullet CUDA, deep selective search with correction history, triple singular extension, and SPSA-tuned pruning.

### How Chess v3 Thinks

1. **Zero-Allocation 64-Bit Bitboards & Magic Sliders**
   Uses 64-bit `long` piece/occupancy bitboards, precomputed magic sliding attack tables (`Attacks.java`), incremental Zobrist + pawn/non-pawn hashes, and 32-bit packed `int` moves.

2. **Quantized `16 KB × 2048` Pairwise NNUE (`chess_v3.nnue`)**
   - Trained via **Bullet CUDA** on **5.0B positions** (`50 superbatches`) from the `hydray_v11` dataset using `0.75 * eval + 0.25 * WDL` loss (`int16` factorizer-merged feature transformer, `int16`/`int32` output buckets).
   - Evaluates with **16 horizontally mirrored king buckets**, zero-copy Null Move accumulator pointers, lazy **Finny-table** accumulator materialization, **8 material output buckets**, and auto-detected **`NnueVector` AVX-512/AVX2 SIMD** (`--add-modules jdk.incubator.vector`) or scalar fallback, plus endgame material and 50-move rule scaling.

3. **4-Way Cache-Line TT, Staged Selective Search & SPSA Pruning**
   Single-array interleaved **4-way 64-byte cache-line Transposition Table** (`TranspositionTable.java`), staged `MovePicker`, `Pawn + Non-Pawn + Continuation Correction History`, `ttPv` & `cutNode` TT tracking, **1024-scale fractional LMR** with depth-scaled bad-capture reductions, QSearch TT probing/storing, `ProbCut`, `Double/Triple/Negative Singular Extensions + Multi-Cut`, CutNode / shallow-TT `IIR`, NMP endgame verification, `RFP`, `Razoring`, `Futility/LMP/SEE` pruning, and adaptive Blitz clock management.

4. **Lazy SMP & Polyglot Opening Book**
   Supports multi-threaded `Threads` Lazy SMP search (`1–16` threads) with shared lockless TT (`Hash` up to `2048 MB`) and optional Polyglot `.bin` book probing (`OwnBook` / `BookFile`).

---

## Verified Playing Strength (Stage 4)

Tested in a **240-game strong-anchor gauntlet** (`8moves_v3.pgn`, `8s + 0.08s` increment via `fastchess` and `Ordo`, `Hash=64`, `--add-modules jdk.incubator.vector`) against 3,425–3,632 CCRL Blitz anchors—with **0 crashes, 0 timeouts, and 0 illegal moves**:

| Opponent | Pinned CCRL Anchor | Chess v3 Score |
| :--- | :---: | :---: |
| **Ethereal 12.75** | 3425 | **42.0 / 60** (70.0%) |
| **Koivisto 7.0** | 3530 | **32.5 / 60** (54.2%) |
| **Koivisto 8.0** | 3592 | **23.0 / 60** (38.3%) |
| **Koivisto 9.0** | 3632 | **17.0 / 60** (28.3%) |

* **Overall Anchored Rating (Stage 4):** **`3,529 ± 27` Ordo Elo** (`114.5 / 240`, `47.7%` vs. 3425–3632 field; avg depth `15.53` vs. `14.44` in `v3.3`)
* **Lazy SMP (`Threads=4` vs `1` at `4+0.05`, 40 games):** **`+117.16 ± 62.71` Elo** (`26.5 / 40`, `100.0%` LOS, `0` crashes/timeouts)
* **Previous Milestones:** `v3.3` (`3,517.4` / `3,519.2`), `v3.2` (`3,418.7` strong anchors / `3,474.3` all-6 pool), `v3.1` (`3,441.4`), `v3.0` (`3,215`).

---

## Easy Setup (Windows, Mac & Linux)

No Java installation and no manual JVM flags needed—the portable bundles include a trimmed SIMD runtime with `chess_v3.nnue` embedded directly.

1. **Download** the full-speed SIMD bundle for your OS from [**Releases**](../../releases):
   - **Windows:** `chess-v3-windows-x64.zip` -> extract and select `chess-v3\chess-v3.exe`
   - **Linux (x64):** `chess-v3-linux-x64.tar.gz` -> extract and select `chess-v3-linux-x64/bin/chess-v3`
   - **Mac (Apple Silicon):** `chess-v3-macos-arm64.tar.gz` -> extract and point to `chess-v3-macos-arm64.app/Contents/MacOS/chess-v3`
   - *(Or run `java --add-modules jdk.incubator.vector -jar chess-v3.jar` on OpenJDK 21+. Avoid the `*-scalar-*` native fallback binaries for strength testing, as they exclude `NnueVector` SIMD.)*
2. **Add to your chess GUI / tester** (**En Croissant**, **Arena**, **CuteChess**, **BanksiaGUI**, **fastchess**):
   - Open **Engines** -> **Add Engine** -> select the extracted `chess-v3` executable.
   - Start playing or running matches.

---

## Supported UCI Options

| Option | Type | Default | Notes |
| :--- | :--- | :--- | :--- |
| `Hash` | spin (1–2048 MB) | `64` | Lockless 128-bit TT size |
| `Threads` | spin (1–16) | `1` | Lazy SMP worker count |
| `EvalFile` | string | `chess_v3.nnue` | Load custom `CV3N` NNUE weights |
| `UseNNUE` | check | `true` | Toggle NNUE vs. Classical PeSTO fallback |
| `OwnBook` / `BookFile` | check / string | `false` / `""` | Enable and point to Polyglot `.bin` book |
| `Clear Hash` | button | — | Clear TT and search heuristics |

---

## Planned Future Improvements for v3 (Stage 3 — 3,600+ Target)
- Upgrade NNUE to multi-layer architecture (`(16 KB → 1024)×2 → 16 → 32 → 1`) trained via Bullet CUDA + SIMD `int8` hidden-layer inference in Java.
- Generate high-depth Chess v3 self-play rescoring data and run multi-round SPSA / SPRT sweeps.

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
chess_v3.nnue                # Quantized Stage 4 Pairwise NNUE weights (~48 MB)
```

---

## License

Licensed under the [MIT License](LICENSE).
