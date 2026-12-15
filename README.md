<div align="center">
  <img src="assets/logo.png" alt="Chess v3 Logo" width="140" />
  <h1>Chess v3</h1>
  <p><strong>A 64-bit bitboard + NNUE Java UCI chess engine — rated ~3,215 CCRL Blitz Elo (+609 Elo over v3 baseline).</strong></p>
  <p>
    <img src="https://img.shields.io/badge/Language-Java%2017%2B-orange?style=flat-square" alt="Language" />
    <img src="https://img.shields.io/badge/Protocol-UCI-blue?style=flat-square" alt="Protocol" />
    <img src="https://img.shields.io/badge/NNUE-(768%E2%86%92512)%C3%972%E2%86%928-purple?style=flat-square" alt="NNUE" />
    <img src="https://img.shields.io/badge/CCRL%20Blitz-3215%20%C2%B1%2047%20Elo-brightgreen?style=flat-square" alt="Rating" />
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
   - Evaluates with lazy **Finny-table** accumulator materialization (`horizontal king mirroring`) and a cache-friendly 8-way `SCRELU_LUT` dot-product kernel (with Classical PeSTO evaluation fallback when `UseNNUE=false`).

3. **Staged Selective Search & SPSA-Tuned Pruning**
   Staged `MovePicker` (`TT` → good captures by `MVV-LVA + CaptHist` → killers → countermove → `1/2/4-ply ContHist` + gravity history with malus → bad captures), `Pawn + Non-Pawn Correction History`, `ProbCut`, `Double/Negative Singular Extensions + Multi-Cut`, `RFP`, `Razoring`, `IIR`, `NMP`, `LMR`, `Futility/LMP/SEE` pruning, and node-fraction + stability time management—all tuned via SPSA on `UHO_2024_8mvs_+085_+094.epd`.

4. **Lazy SMP & Polyglot Opening Book**
   Supports multi-threaded `Threads` Lazy SMP search with shared lockless TT (`Hash` up to `2048 MB`) and optional Polyglot `.bin` book probing (`OwnBook` / `BookFile`).

---

## Verified Playing Strength

Tested in a **180-game UHO 2024 gauntlet** (`UHO_2024_8mvs_+085_+094.epd`, `10s + 0.1s` increment via `fastchess` and `Ordo`) against calibrated 3,138–3,425 CCRL Blitz engines—with **0 crashes, 0 timeouts, and 0 illegal moves**:

| Opponent | CCRL Blitz Rating | Chess v3 Score | W / D / L |
| :--- | :---: | :---: | :---: |
| **Weiss 1.3** | 3138 | **31.0 / 60** (51.7%) | 26 / 10 / 24 |
| **Weiss 2.0** | 3319 | **26.5 / 60** (44.2%) | 17 / 19 / 24 |
| **Ethereal 12.75** | 3425 | **16.5 / 60** (27.5%) | 8 / 17 / 35 |

* **Overall Anchored Rating:** **`3,215.1 ± 46.9` CCRL Blitz Elo** (`74.0 / 180`, `41.1%` vs. 3138–3425 field)
* **NNUE vs. Phase 1 Classical (100 games, `8s + 0.08s` UHO 2024):** **`85.0 / 100`** (**`+301.3 ± 86.5` Elo**, `79W - 12D - 9L`, `100.0% LOS`)
* **SPSA Tuned vs. Untuned (100 games, `8s + 0.08s` UHO 2024):** **`55.0 / 100`** (**`+34.9 ± 45.9` Elo**, `35W - 40D - 25L`, `93.4% LOS`)

---

## Easy Setup (Windows, Mac & Linux)

No coding, no setup commands, and no extra weight downloads needed (`chess_v3.nnue` is bundled directly inside the binaries).

1. **Download** the file for your computer from the [**Releases**](../../releases) page:
   - **Windows:** `chess-v3-windows-x64.exe`
   - **Mac (Apple Silicon):** `chess-v3-macos-arm64`
   - **Linux (x64):** `chess-v3-linux-x64`
   - *(Or run `java -jar chess-v3.jar` from any platform with Java 17+.)*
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

## Planned Future Improvements for v3
- Upgrade NNUE to **8–16 King Buckets** (`768`/`1024` hidden neurons, pairwise SCReLU) trained for 40–60+ superbatches via Bullet.
- Enable **Java Vector API (`ShortVector` AVX2)** under standard OpenJDK (`--add-modules jdk.incubator.vector`).
- Deepen **SPSA** tuning (15,000–25,000 games) including fractional LMR, `ContHist` margins, and time management.
- Add fractional-ply LMR, threat/king-danger history, and endgame material scaling.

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
 ├── Evaluator.java          # Classical PeSTO + positional fallback evaluator
 ├── OpeningBook.java        # Polyglot (.bin) opening book reader
 ├── Search.java             # Lazy SMP, Staged MovePicker, ContHist, CorrHist, ProbCut, Singular & SPSA margins
 └── Perft.java              # Move-generation verifier
chess_v3.nnue                # Trained quantized NNUE weights (~785 KB)
```

---

## License

Licensed under the [MIT License](LICENSE).
