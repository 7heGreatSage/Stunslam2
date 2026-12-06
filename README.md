# mcstnslm (Minecraft 1.21.11 Fabric)

Client-side Fabric mod for **Minecraft 1.21.11** that performs a legit-paced stun slam (with multi-tick swap/hit delays instead of a 1-tick swap) and fall-distance-aware mace selection.

## Behavior

- **Holding an Axe** (hitting a player blocking with a shield):
  - Breaks the shield with the axe, then swaps to a Mace in your hotbar after a short tick delay and slams.
  - If no Mace is in your hotbar, it only breaks the shield.
- **Holding a Spear** (hitting a player blocking with a shield):
  - Swaps to an Axe in your hotbar to break the shield, then swaps to a Mace (if present) and stun slams.
  - If no Mace is in your hotbar, it only breaks the shield with the Axe.
- **Holding a Sword**:
  - If the opponent is blocking with a shield and a Mace (+ Axe) is in your hotbar: breaks the shield with the Axe and stun slams with the Mace.
  - If the opponent is **not** blocking with a shield and a Mace is in your hotbar: swaps to the Mace and slams normally.
- **Mace Selection Priority**:
  - **Default (not falling)**: Prefers **Density**; if only **Breach** is present, uses **Breach** (falls back to any Mace).
  - **Falling < 9 blocks**: Prefers **Breach** (falls back to **Density**, then any Mace).
  - **Falling ≥ 9 blocks**: Prefers **Density** (falls back to **Breach**, then any Mace).

## Building

Requires **Java 21** (and **Gradle 9.2+** or IntelliJ IDEA with Gradle).

```bash
gradle build
```

The compiled mod JAR will be output to `build/libs/mcstnslm-1.0.0.jar`.
