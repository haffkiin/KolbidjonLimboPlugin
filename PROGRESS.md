# PROGRESS.md — Журнал прогресса KolbidjonLimboPlugin

Последнее обновление: **2026-12-19**  
Репозиторий: `haffkiin/KolbidjonLimboPlugin` | Сервер: `hi4.qwertyx.host:27696` (Paper `26.2`)  
Автотесты: `BedWarsCheck`, `DropperCheck`, `LimboAuditCheck`, `LimboPingCheck`, `LimboUpgradeCheck`, `MinigamesCheck`, `SkyWarsWorldCheck` — **7/7 PASS**

---

## Текущий статус
- **Сборка:** `KolbidjonLimboPlugin v3.2.0` (`196,738` байт) — 13 мини-игр, включая новую карту паркура **Дроппер (`/dropper`)** на 10 тематических шахт.
- **Команды:** `/games`, `/back [force]`, `/stay`, `/bw`, `/sw`, `/hs`, `/gifts`, `/cookie`, `/bridge`, `/gravity`, `/tntrun`, `/spleef`, `/sumo`, `/mace`, `/parkour [reset|dropper]`, `/dropper [1-10|menu|reset]`, `/cp [set|reset]`.

## Выполненные этапы
- **2026-12-19 — Карта паркура «Дроппер» (`/dropper`) v3.2.0:**
  - Добавлена отдельная вертикальная карта паркура **Дроппер** (`DropperArenaBuilder`, `DropperManager`): 10 тематических шахт по 96 блоков высоты (от «Ледяного Колодца» до «Новогодней Звезды»), 4 чередующихся типа препятствий с гарантированным проходом, меню выбора уровня (`/dropper menu`), таймер забега и рекорды.
  - **Полная изоляция от Parkour Pyramid:** отдельные координаты (`world_minigames`, `X=5500`, шаг `Z=40`), ноль датапаков и командных блоков, собственный `Mode.DROPPER`, отдельный `dropper_progress.yml` (не затирает `parkour_checkpoints.yml`), собственный Scoreboard (скрывает `Level` Пирамиды), перехват `FALL`/`VOID` урона без экрана смерти и без телепорта на `0 81 13`, анти-чиз на промежуточных платформах, блокировка `Saturation` от датапака Пирамиды.
  - Добавлен новый слот в `/games` (слот 25), команда `/dropper [1-10|menu|reset]` (алиасы `/дроппер`, `/drop`) и `/parkour dropper`.
  - TDD: сначала написан и проверен на падение `DropperCheck.java`, затем реализация — все 7/7 автотестов зелёные.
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
