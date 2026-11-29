# BroadVoice

Broadcast de voz e NPCs para **Paper 1.21+** com **Simple Voice Chat** — by **oiVoid**. Cor principal: azul claro `#4FC3F7`.

## Requisitos
Paper 1.21+, Java 21 e o plugin [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat) (jogadores precisam do mod).

## Download
Aba **Actions** → último build → **Artifacts** → `BroadVoice`. Tag `v1.0.0` publica o jar em **Releases**.
Manual: `mvn clean package` → `target/BroadVoice.jar`.

## Comandos
- `/broadvoice [on|off]` — todos os jogadores ouvem sua voz (`broadvoice.use`)
- `/broadvoice npc controlar <npc> [global]` — sua voz sai pelo NPC (`broadvoice.npc.control`)
- `/broadvoice npc parar` · `/broadvoice npc list`
- `/broadvoice npc set|remove <jogador>` — **somente OP**

Quem tem apenas `broadvoice.npc.control` pode controlar NPCs, mas nunca setar ou remover um NPC.
