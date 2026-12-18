<div align="center">
  <img src="assets/logo.png" alt="Chess v3 Logo" width="140" />
  <h1>Chess v3</h1>
  <p><strong>A 64-bit bitboard + AVX-512/AVX2 SIMD NNUE Java UCI chess engine — rated 3,583.2 ± 60.6 CCRL Blitz Elo (+141.8 Elo over v3.1 / +368 Elo over v3.0).</strong></p>
  <p>
    <img src="https://img.shields.io/badge/Language-Java%2017%2B-orange?style=flat-square" alt="Language" />
    <img src="https://img.shields.io/badge/Protocol-UCI-blue?style=flat-square" alt="Protocol" />
    <img src="https://img.shields.io/badge/NNUE-(16%C3%97768%E2%86%921024)%C3%972%20Pairwise%E2%86%928-purple?style=flat-square" alt="NNUE" />
    <img src="https://img.shields.io/badge/CCRL%20Blitz-3583%20%C2%B1%2061%20Elo-brightgreen?style=flat-square" alt="Rating" />
    <img src="https://img.shields.io/badge/License-MIT-lightgrey?style=flat-square" alt="License" />
  </p>
</div>

---

## About the Engine

**Chess v3** is the flagship engine of the Chess Engine series by Anirudh—combining a 64-bit bitboard & magic-slider core, lockless 4-way cache-line cluster Transposition Table, an **NNUE (`(16 KB × 768 → 1024)×2 Pairwise SCReLU → 8` with merged Input Factorizer)** trained on **3.5 billion positions** with Bullet CUDA, deep selective search with 2-ply continuation correction history, and SPSA-tuned pruning on UHO 2024 openings.

### How Chess v3 Thinks

1. **Zero-Allocation 64-Bit Bitboards & Magic Sliders**
   Uses 64-bit `long` piece/occupancy bitboards, precomputed magic sliding attack tables (`Attacks.java`), incremental Zobrist + pawn/non-pawn hashes, and 32-bit packed `int` moves.

2. **Quantized `16 KB × 1024` Pairwise SCReLU NNUE (`chess_v3.nnue`)**
   - Trained via **Bullet CUDA** on **3.5B positions** (`35 superbatches`) from the `hydray_v11` dataset using `0.75 * eval + 0.25 * WDL` loss (`int16` factorizer-merged feature transformer, `int16`/`int32` output buckets).
   - Evaluates with **16 horizontally mirrored king buckets**, lazy **Finny-table** accumulator materialization, **8 material output buckets**, and auto-detected **`NnueVector` AVX-512/AVX2 SIMD** (`--add-modules jdk.incubator.vector`) or unrolled scalar fallback, plus endgame material and 50-move rule scaling.

3. **4-Way Cache-Line TT, Staged Selective Search & SPSA Pruning**
   Single-array interleaved **4-way 64-byte cache-line Transposition Table** (`TranspositionTable.java`), staged `MovePicker` (`TT` → good captures by `MVV-LVA + CaptHist` → killers → countermove → `1/2/3/4-ply ContHist` + gravity history with malus → bad captures), `Pawn + Non-Pawn + 1/2-ply Continuation Correction History`, `ttPv` & `cutNode` TT tracking, **1024-scale fractional LMR** with deeper LMR re-searches, QSearch TT probing/storing, `ProbCut`, `Double/Negative Singular Extensions + Multi-Cut`, NMP endgame verification, `RFP`, `Razoring`, `IIR`, `Futility/LMP/SEE` pruning, and adaptive Blitz clock management—SPSA-tuned across **1,920 UHO 2024 games** for Stage 2.

4. **Lazy SMP & Polyglot Opening Book**
   Supports multi-threaded `Threads` Lazy SMP search with shared lockless TT (`Hash` up to `2048 MB`) and optional Polyglot `.bin` book probing (`OwnBook` / `BookFile`).

---

## Verified Playing Strength (`v3.2`)

Tested in a **250-game UHO 2024 gauntlet** (`UHO_2024_8mvs_+085_+094.epd`, `10s + 0.1s` increment via `fastchess` and `Ordo`, running with `--add-modules jdk.incubator.vector`) against calibrated 3,138–3,425 CCRL Blitz engines—with **0 crashes, 0 timeouts, and 0 illegal moves**:

| Opponent | CCRL Blitz Rating | Chess v3 Score | Opponent Score |
| :--- | :---: | :---: | :---: |
| **Weiss 1.3** | 3138 | **75.5 / 83** (91.0%) | 7.5 (9.0%) |
| **Weiss 2.0** | 3319 | **65.0 / 83** (78.3%) | 18.0 (21.7%) |
| **Ethereal 12.75** | 3425 | **56.5 / 84** (67.3%) | 27.5 (32.7%) |

* **Overall Anchored Rating (`v3.2`):** **`3,583.2 ± 60.6` CCRL Blitz Elo** (`197.0 / 250`, `78.8%` vs. 3138–3425 field)
* **Stage 2 Progression (`8s + 0.08s` UHO 2024):**
  * Bullet `16 KB × 1024` Pairwise NNUE vs. Stage 1 (`v3.1`, `3,441.4`): **`59.5 / 100`** (**`+66.8 ± 48.1` Elo**, `40W - 39D - 21L`, `99.8% LOS`)
  * 1,920-game Stage 2 SPSA Tuning vs. Untuned Stage 2: **`87.0 / 160`** (**`+30.5 ± 32.6` Elo**, `48W - 78D - 34L`, `96.8% LOS`)
  * 2-Way Cache-Line TT + `ContCorr2` + Search Fixes vs. Stage 2 SPSA: **`67.5 / 120`** (**`+43.7 ± 42.3` Elo**, `39W - 57D - 24L`, `98.0% LOS`)
  * 4-Way Cache-Line TT + Blitz Time Management vs. 2-Way Cluster TT: **`64.5 / 120`** (**`+26.1 ± 42.0` Elo**, `34W - 61D - 25L`, `89.0% LOS`)
* **Previous Stage 1 Baseline (`v3.1`):** **`3,441.4 ± 52.4` CCRL Blitz Elo** (`118.5 / 180` across the same anchors).

---

## Easy Setup (Windows, Mac & Linux)

No coding, no setup commands, and no extra weight downloads needed (`chess_v3.nnue` is bundled directly inside the binaries).

1. **Download** the file for your computer from the [**Releases**](../../releases) page:
   - **Windows:** `chess-v3-windows-x64.exe`
   - **Mac (Apple Silicon):** `chess-v3-macos-arm64`
   - **Linux (x64):** `chess-v3-linux-x64`
   - *(Or run `java --add-modules jdk.incubator.vector -jar chess-v3.jar` on OpenJDK 21+ for full AVX-512/AVX2 SIMD acceleration.)*
2. *(Mac & Linux only)* Allow the file to run by opening Terminal in your download folder and running:
   ```bash
   chmod +x chess-v3-*
   ```
3. **Add to your chess app** (such as **En Croissant**, **Arena**, **CuteChess**, **BanksiaGUI**, or **Lucas Chess**):
   - Open **Engines** → **Add Engine** → choose the file you downloaded.
   - Start playing or analyzing.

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
 ├── Nnue.java               # (16x768->1024)x2 Pairwise->8 NNUE with Finny tables
 ├── NnueKernel.java         # NNUE vector/scalar backend abstraction
 ├── NnueVector.java         # AVX-512/AVX2 jdk.incubator.vector SIMD kernel
 ├── Evaluator.java          # Classical PeSTO + positional fallback evaluator
 ├── OpeningBook.java        # Polyglot (.bin) opening book reader
 ├── Search.java             # Lazy SMP, Staged MovePicker, ContHist, 1/2-ply CorrHist, ProbCut, Singular & SPSA margins
 └── Perft.java              # Move-generation verifier
chess_v3.nnue                # Quantized Stage 2 Pairwise NNUE weights (~24 MB)
colab/
 └── Stage2_Train_ChessV3_Bullet_Colab.ipynb  # Google Colab Free T4 Bullet CUDA trainer
```

---

## License

Licensed under the [MIT License](LICENSE).
