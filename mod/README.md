# IOL Craft mod (Fabric, Minecraft 26.4)

Single jar, no Fabric API. Server-side logic (works in single player); the client only needs the same jar.
Talks to the backend over HTTP: [`../docs/api-contract.md`](../docs/api-contract.md) (v2).

## In game
- **Edificio IOL:** the first time a player joins a world, a village-style hall (cobblestone, oak logs,
  glass panes, spruce floor, glowstone roof) is built 9 blocks in front of them. It has the Terminal in the
  middle and four agent villagers at their stalls: Herrero (armorer), Cartógrafo, Clérigo and Aldeano tonto.
  They stay put (no AI) and are tagged `iolcraft_agent`.
- **Terminal IOL** = any **lodestone** (a sign says "Terminal IOL"). Right-click it to open a chest menu:
  instruments (gold ingot = CEDEAR, iron ingot = acción, paper = bono, wheat = FCI) → Comprar ×1/×5/×10 (emerald)
  or Vender ×1 (redstone) → Confirmar / Cancelar → `POST /terminal/order` (market order).
  Sneak + right-click keeps the vanilla lodestone behaviour.
- **Villager offers:** every 20 s each agent villager's name shows its offer from `GET /offer`
  (e.g. "Vendo YPF a 30 esmeraldas", green; advice in gold).
  - Offers where the villager **sells** use the **real vanilla trading screen**: N emeralds → Certificate.
    When the trade completes, the mod calls `POST /offer/accept`; if IOL refuses, the trade is undone
    (certificate taken back, emeralds refunded). Reason, expiry and "puede no ejecutarse" are in the certificate lore.
  - Offers where the villager **buys** open a small menu: Aceptar (you need the Certificate) / Cerrar.
  - Cleric and nitwit only talk: right-click shows their line in chat.
- **Certificates:** paper items (uncommon rarity) named `Certificado <TIPO> <SYMBOL> ×N`, with lore and a
  custom-data tag (`symbol`, `quantity`) used to find them when selling.

## Config
`config/iolcraft.properties` in the game folder (created on first start):
```
backend_url=http://localhost:8000
access_key=<given privately>
```

## Hooks (mixins)
- `PlayerList.placeNewPlayer` TAIL: builds the hall once per player (tag `iolcraft_building_built`).
- `ServerPlayerGameMode.useItemOn` HEAD: lodestone → Terminal.
- `Villager.mobInteract` HEAD: agent villagers → trade screen, offer menu or line.
- `AbstractVillager.notifyTrade` TAIL: completed vanilla trade → `/offer/accept` (undo if refused).
- `MinecraftServer.tickServer` TAIL: refreshes offers every 400 ticks.
- All targets are preloaded at startup, so a broken hook fails immediately (`defaultRequire: 1`).

## Build
`./build.sh` uses the JDK bundled with the Minecraft launcher and copies the jar to `../release/mods/`.

## Verified / not verified
- Verified: every Minecraft API checked with `javap` against the 26.4 jar; builds; dev client starts with all
  mixins applied and no errors.
- Not verified in a running world: the hall build, menus, vanilla trade + undo, offer signs and backend round trips.
