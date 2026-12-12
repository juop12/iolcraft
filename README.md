# IOL Craft: invest with IOL from Minecraft

Hackathon project for **HackaIOL** (ITBA × IOL Inversiones), 2026-12-12.

You give emeralds to a villager and get back a real CEDEAR. The villagers are AI agents that operate
an IOL account through the **IOL MCP**: they explain the instrument, ask for your confirmation and
place the order. What you buy comes back to your inventory as a Certificate.
Full idea: [`docs/idea.md`](docs/idea.md) (in Spanish).

> Runs against the **IOL simulator** (the hackathon's team account), not the real market.

## Try it (judges)
1. Install the mod: follow [`release/README.md`](release/README.md) (2 drags + 1 click, no Java needed).
2. Demo steps: *coming soon.*

## Repo layout
| Path | What |
|---|---|
| `release/` | **What you install:** the compiled mod (`mods/`) and the Fabric launcher profile (`versions/`) |
| `mod/` | Fabric mod source (Java, Minecraft 26.4, Fabric Loader 0.20.1) |
| `backend/` | Python agent backend: Gemini + IOL MCP tools |
| `docs/` | Idea document and the hackathon opening slides |

## Build the mod
```bash
mod/build.sh   # builds with the JDK bundled in the Minecraft launcher, copies the jar to release/mods/
```

## Team
- Julian Stiefkens ([@juop12](https://github.com/juop12))
- [@fransetti](https://github.com/fransetti)
- [@Fjmoya-uba](https://github.com/Fjmoya-uba)

*Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft. Not financial advice.*
