# PROGRESS.md — Журнал прогресса KolbidjonLimboPlugin

Последнее обновление: **2026-12-19**  
Репозиторий: `haffkiin/KolbidjonLimboPlugin` | Сервер: `hi4.qwertyx.host:27696` (Paper `26.2`)  
Автотесты: `BedWarsCheck`, `DropperCheck`, `ExtraParkourCheck`, `LimboAuditCheck`, `LimboPingCheck`, `LimboUpgradeCheck`, `MinigamesCheck`, `SkyWarsWorldCheck` — **8/8 PASS**

---

## Текущий статус
- **Сборка:** `KolbidjonLimboPlugin v3.4.0` — 13 мини-игр + **5 реальных скачанных карт** паркура и дроппера: **Parkour Pyramid**, **Parkour Spiral 3**, **Parkour Town**, **The Easiest Dropper** и **The Drop 2**.
- **Команды:** `/games`, `/back [force]`, `/stay`, `/bw`, `/sw`, `/hs`, `/gifts`, `/cookie`, `/bridge`, `/gravity`, `/tntrun`, `/spleef`, `/sumo`, `/mace`, `/parkour [menu|pyramid|spiral|town|easydropper|dropper|reset]`, `/spiral [reset]`, `/town [reset]`, `/easydropper [1-10|menu|reset]`, `/dropper [1-10|menu|reset|easy]`, `/cp [set|reset]`.

## Выполненные этапы
- **2026-12-19 — Лёгкая реальная карта Дроппера «The Easiest Dropper» (v3.4.0):**
  - Добавлена вторая реальная карта дроппера **`The Easiest Dropper`** (`world_dropper_easiest`, вырезаны только 1 157 нужных чанков — всего `5.56 MB`, обезврежено `115` командных блоков, 0 датапаков).
  - **10 лёгких ярких уровней:** Радужный Тоннель (с авто-окном 3×3 и порталом в 2-ю шахту), GLaDOS, Игровой ПК, Маленький Мир, Метрополис, Солнечная Система, Незер, Пиксель-Арт, Анатомия (без воды, как в оригинале) и Радуга.
  - Команды `/easydropper [1-10|menu|reset]` (алиасы `/edrop`, `/edropper`, `/легкийдроппер`), `/dropper easy`, `/parkour easydropper`, кнопка в `/parkour menu` (слот 14) и переключатель карт в `/dropper menu` (слот 22), независимый прогресс (`<uuid>:easiest`).
  - TDD: расширен `ExtraParkourCheck`, пройдены **8/8 автотестов**.
- **2026-12-19 — Фикс конвертации карт 26.3 → 26.2 и механик паркура/дроппера (v3.3.1):**
  - **Полная конвертация NBT `BlockState` (`26.3` `DataVersion=5023` → `26.2` `DataVersion=4903`)** для `world_parkour_spiral3` (`5 397` чанков/сущностей) и `world_parkour_town` (`5 131` чанк/сущность): `261 389` записей `palette`, `block_state` и `DisplayState` переведены из нового формата 26.3 (`TAG_String` / `{"": ...}` / `{id, properties}`) в формат 26.2 (`{Name, Properties}`), `verify_errors = 0`. Исправлена пустота блоков и спам `Recoverable errors` / `Invalid block entity` в логах.
  - **ExtraParkourManager:** исправлен спавн `Parkour Town` (`0.5, 52.0, -14.5` попадало в воду `z=-15` → перенесено на `0.5, 52.0, -13.5`, песок перед стартовой плитой); добавлены все **24 оригинальные зоны сброса левитации** (`SPIRAL3_CLEAR_ZONES`) из `map_commands.mcfunction` `Parkour Spiral 3`.
  - **Автовозврат:** таймер обратного отсчёта перед автовозвратом на основной сервер увеличен с `5` до **`15` секунд** (`return-countdown-seconds: 15`, плавный pitch звука в пределах `[0.5, 2.0]`).
  - **ExtraParkourManager & DropperManager:** игроки в `CREATIVE`/`SPECTATOR` (`shouldSkipMovementChecks`) больше не телепортируются проверками паркура/дроппера.
  - TDD: расширены `ExtraParkourCheck` и `DropperCheck`, пройдены **8/8 автотестов**.
- **2026-12-19 — Реальные скачанные карты «The Drop 2», «Parkour Spiral 3» и «Parkour Town» (v3.3.0):**
  - Скачаны оригинальные карты из интернета: **The Drop 2** (Chocobodo, `minecraftmaps.com`, 10 уровней высотой `Y=313 → -63`), **Parkour Spiral 3** и **Parkour Town** (официальный `hielkemaps.com`).
  - **Полная защита от конфликтов с Parkour Pyramid:** из `Spiral 3` и `Town` полностью вырезаны конфликтующие датапаки `main:`; во всех 3 мирах перед загрузкой очищены строки `Command` у командных блоков прямо в `.mca` (102 + 87 + 44 = **233 блока обезврежены**, 0 осталось) + страховка в `ChunkLoadEvent`.
  - **ExtraParkourManager:** загружает `world_parkour_spiral3` (все **10 оригинальных зон левитации и плавного падения** перенесены в Java!) и `world_parkour_town` (телепорт-пад и финиш `Y=320` в Java), отдельные чекпоинты `extra_parkour_checkpoints.yml`, свой Scoreboard, единое меню `/parkour menu` (слот 14 в `/games`).
  - **DropperManager:** переведён на реальную карту `world_dropper_thedrop2` (все 10 точных координат спавна и кнопок `WARPED_BUTTON`, победа по воде на `Y <= -55` или по кнопке, ночное зрение, перехват `FALL`/`VOID` без экрана смерти, резервный откат на `DropperArenaBuilder`).
  - TDD: добавлен `ExtraParkourCheck.java`, пройдены **8/8 автотестов**.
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
