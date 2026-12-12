# IOL Craft mod (Fabric, Minecraft 26.4)

Single jar, no Fabric API. Build: `./build.sh` (uses the launcher's bundled JDK 25, copies the jar to `../release/mods/`).

## Talking to villagers
- Stand within **6 blocks** of a villager and type in chat. The **nearest** villager answers.
  - Your message still shows in chat as usual.
  - The mod shows `[Cartógrafo] pensando...`, then calls the backend `POST /chat` without blocking the game.
  - The reply appears in green as `<[Cartógrafo] Aldeano> ...`, and the villager looks at you.
- The villager's profession is sent to the backend: `farmer`, `librarian`, `armorer`/`weaponsmith`/`toolsmith`, `cartographer`, `cleric`, `nitwit`, `none`, …
- If the backend proposes an order (`pending_order`), you see a confirmation box with the instrument, quantity, price, total in ARS and emeralds.
  - Type **CONFIRMAR** or **CANCELAR**. Those two words are not broadcast to chat.
  - **CONFIRMAR** first checks that you have enough emeralds, then calls `POST /confirm`. If the reply is `ok`, it takes `emeralds_charged` emeralds and gives you a **Certificate**: paper with a name colored by type (white acción, gold CEDEAR, aqua bono, green FCI) and lore with type, quantity, price, IOL order number and status. If your inventory is full, the Certificate drops at your feet.
  - **CANCELAR** calls `POST /cancel`.
- If the backend is down, the chat says so in red, including the URL it tried.
- Contract: [`../docs/api-contract.md`](../docs/api-contract.md).

## Config
`config/iolcraft.properties` in the Minecraft folder. The mod creates it on first launch:
```
backend_url=http://localhost:8000
```

## Code
| File | Role |
|---|---|
| `src/main/java/.../mixin/PlayerListChatMixin.java` | Hook: `PlayerList.broadcastChatMessage(PlayerChatMessage, ServerPlayer, ChatType.Bound)` at HEAD, cancellable |
| `src/main/java/.../VillagerChat.java` | Nearest villager, pending orders per player, CONFIRMAR/CANCELAR, emeralds, Certificate item |
| `src/main/java/.../BackendClient.java` | Async JSON POST with `java.net.http` + Gson (bundled with Minecraft) |
| `src/main/java/.../IolConfig.java` | Reads/creates the config file |
| `src/client/java/.../mixin/TitleScreenMixin.java` | "IOL Craft loaded" on the main menu |

## Verified / not verified (2026-12-12)
- Verified:
  - compiles against 26.4 (every Minecraft API checked with `javap`);
  - the dev client starts with `[iolcraft] loaded!` and creates the config file;
  - **no mixin errors**. The mod loads the `PlayerList` class at startup on purpose, so a broken chat hook fails right away.
- Not verified, because nobody drove the game UI:
  - the in-world chat → villager → backend round trip;
  - the confirmation flow, the Certificate item and the emerald removal.

  These need a running backend and a player in a world. Test by spawning a villager (`/summon villager ~ ~ ~ {VillagerData:{profession:"minecraft:cartographer"}}`) and typing next to it.
