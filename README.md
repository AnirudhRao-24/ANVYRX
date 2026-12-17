<div align="center">
  <img src="assets/logo.png" alt="Chess v3 Logo" width="140" />
  <h1>Chess v3</h1>
  <p><strong>A 64-bit bitboard + AVX-512/AVX2 SIMD NNUE Java UCI chess engine — rated ~3,441 CCRL Blitz Elo (+226 Elo over v3.0 / +835 Elo over v3 baseline).</strong></p>
  <p>
    <img src="https://img.shields.io/badge/Language-Java%2017%2B-orange?style=flat-square" alt="Language" />
    <img src="https://img.shields.io/badge/Protocol-UCI-blue?style=flat-square" alt="Protocol" />
    <img src="https://img.shields.io/badge/NNUE-(768%E2%86%92512)%C3%972%E2%86%928-purple?style=flat-square" alt="NNUE" />
    <img src="https://img.shields.io/badge/CCRL%20Blitz-3441%20%C2%B1%2052%20Elo-brightgreen?style=flat-square" alt="Rating" />
    <img src="https://img.shields.io/badge/License-MIT-lightgrey?style=flat-square" alt="License" />
  </p>
</div>

---

## About the Engine

**Chess v3** is the final flagship engine of the Chess Engine series by Anirudh—combining a 64-bit bitboard & magic-slider core, lockless 128-bit Lazy SMP Transposition Table, an **NNUE (`(768 → 512)×2 → 8` SCReLU)** trained on **2.5 billion positions**, deep selective search with staged move picking, and SPSA-tuned pruning on UHO 2024 openings.

### How Chess v3 Thinks

1. **Zero-Allocation 64-Bit Bitboards & Magic Sliders**
   Uses 64-bit `long` piece/occupancy bitboards, precomputed magic sliding attack tables (`Attacks.java`), incremental Zobrist + pawn/non-pawn hashes, and 32-bit packed `int` moves.

2. **Quantized `(768 → 512)×2 → 8` SCReLU NNUE (`chess_v3.nnue`)**
   - Trained on **2.5B positions** (`25 superbatches`) from the `hydray_v11` dataset using `0.75 * eval + 0.25 * WDL` loss (`int16` feature transformer, `int16`/`int32` output buckets).
   - Evaluates with lazy **Finny-table** accumulator materialization (`horizontal king mirroring`), auto-selecting **`NnueVector` AVX-512/AVX2 SIMD** (`--add-modules jdk.incubator.vector`) or the cache-friendly 8-way `SCRELU_LUT` fallback, plus endgame material and 50-move rule scaling.

3. **Staged Selective Search & SPSA-Tuned Pruning**
   Staged `MovePicker` (`TT` → good captures by `MVV-LVA + CaptHist` → killers → countermove → `1/2/3/4-ply ContHist` + gravity history with malus → bad captures), `Pawn + Non-Pawn + Continuation Correction History`, `ttPv` & `cutNode` TT tracking, **1024-scale fractional LMR** with deeper LMR re-searches, QSearch TT probing/storing, `ProbCut`, `Double/Negative Singular Extensions + Multi-Cut`, NMP endgame verification, `RFP`, `Razoring`, `IIR`, `Futility/LMP/SEE` pruning, and node-fraction + stability time management—all tuned across **1,920 UHO 2024 SPSA games**.

4. **Lazy SMP & Polyglot Opening Book**
   Supports multi-threaded `Threads` Lazy SMP search with shared lockless TT (`Hash` up to `2048 MB`) and optional Polyglot `.bin` book probing (`OwnBook` / `BookFile`).

---

## Verified Playing Strength

Tested in a **180-game UHO 2024 gauntlet** (`UHO_2024_8mvs_+085_+094.epd`, `10s + 0.1s` increment via `fastchess` and `Ordo`, running with `--add-modules jdk.incubator.vector`) against calibrated 3,138–3,425 CCRL Blitz engines—with **0 crashes, 0 timeouts, and 0 illegal moves**:

| Opponent | CCRL Blitz Rating | Chess v3 Score | W / D / L |
| :--- | :---: | :---: | :---: |
| **Weiss 1.3** | 3138 | **48.5 / 60** (80.8%) | 44 / 9 / 7 |
| **Weiss 2.0** | 3319 | **36.5 / 60** (60.8%) | 31 / 11 / 18 |
| **Ethereal 12.75** | 3425 | **33.5 / 60** (55.8%) | 23 / 21 / 16 |

* **Overall Anchored Rating (Stage 1):** **`3,441.4 ± 52.4` CCRL Blitz Elo** (`118.5 / 180`, `65.8%` vs. 3138–3425 field)
* **Stage 1 Progression (`8s + 0.08s` UHO 2024):**
  * Vector SIMD vs. `v3.0 (3,215)`: **`75.0 / 100`** (**`+190.9 ± 48.6` Elo**, `58W - 34D - 8L`, `100.0% LOS`)
  * Fractional LMR + Search Upgrades vs. SIMD: **`61.5 / 100`** (**`+81.4 ± 49.4` Elo**, `40W - 43D - 17L`, `99.96% LOS`)
  * 1,920-game SPSA Sweep vs. Stage 1 Untuned: **`51.0 / 100`** (**`+7.0 ± 43.3` Elo**, `28W - 46D - 26L`, `62.4% LOS`)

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

## Planned Future Improvements for v3 (Stage 2)
- Upgrade NNUE to **8–16 King Buckets** (`768`/`1024` hidden neurons, pairwise SCReLU) trained for 40–60+ superbatches via Bullet.
- Generate high-depth Chess v3 self-play rescoring data and run 5,000+ game SPSA / SPRT sweeps.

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
 ├── TranspositionTable.java # Lockless 128-bit power-of-2 hash table
 ├── Nnue.java               # (768->512)x2->8 SCReLU NNUE with Finny tables & SCRELU_LUT
 ├── NnueKernel.java         # NNUE vector/scalar backend abstraction
 ├── NnueVector.java         # AVX-512/AVX2 jdk.incubator.vector SIMD kernel
 ├── Evaluator.java          # Classical PeSTO + positional fallback evaluator
 ├── OpeningBook.java        # Polyglot (.bin) opening book reader
 ├── Search.java             # Lazy SMP, Staged MovePicker, ContHist, CorrHist, ProbCut, Singular & SPSA margins
 └── Perft.java              # Move-generation verifier
chess_v3.nnue                # Trained quantized NNUE weights (~785 KB)
```

---

## License

Licensed under the [MIT License](LICENSE).
