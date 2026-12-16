# PROGRESS.md — Журнал прогресса KolbidjonLimboPlugin

Последнее обновление: **2026-12-16**  
Репозиторий: `haffkiin/KolbidjonLimboPlugin` | Сервер: `hi4.qwertyx.host:27696` (Paper `26.2`)  
Автотесты: `LimboPingCheck`, `MinigamesCheck`, `BedWarsCheck` — **PASS**

---

## Текущий статус
- **Сборка:** `KolbidjonLimboPlugin v2.0.0` — залито и работает на `hi4.qwertyx.host:27696` вместе с `Simple Voice Chat v2.6.27` (`port=-1`) и `KolbidjonResourcePack v12`.
- **Команды:** `/games`, `/back [force]`, `/stay`, `/bw`, `/sw`, `/tntrun`, `/spleef`, `/sumo`, `/mace`.

## Выполненные этапы
- **2026-12-15 — BedWars (`/bw`) и фикс PvP в SkyWars:**
  - Полноценный BedWars: 4 базы (Красная, Синяя, Зелёная, Жёлтая), генераторы ресурсов, магазин (включая Булаву 26.2 и Wind Charges), 5 командных апгрейдов, авто-ресет арены.
  - Исправлен баг бессмертия в SkyWars (блокировка навязанных `Saturation` и `Adventure` от датапака Parkour Pyramid).
- **2026-12-14 — Раунды TNT Run / Spleef, анти-кемпинг и отключение мобов:**
  - Жизненный цикл `IDLE → COUNTDOWN → ACTIVE → ENDING`, наблюдатели (`SPECTATOR`), победитель с Title и фейерверками, счётчик побед за сессию, Двойной прыжок (Перо, 3 заряда) в TNT Run, снежки ломают снег в Spleef.
  - Анти-кемпинг: стены на 4 блока + 3 блока барьера, проверка пола каждые 2 тика по 5 точкам хитбокса.
  - Полное отключение естественного спавна враждебных мобов во всех мирах Лимбо + обложка `server-icon.png` (64×64).
- **2026-12-13 — Межсерверный чат (`hi4 ↔ nsk1`):** двусторонний мост поверх `PaperServerListPingEvent`.
- **2026-12-12 — Релиз Лимбо v2.0.0:**
  - Parkour Pyramid (`world_parkour`, 35+ комнат), CubeCraft SkyWars (2 карты: Сакура-Цитадель и Огненный Вулкан), TNT Run, Sumo Knockback, Mace + Wind Charge FFA, Spleef.
  - Обратный Heartbeat (`nsk1 → hi4`) с автовозвратом после старта `nsk1` (ждёт окончания активной катки).
