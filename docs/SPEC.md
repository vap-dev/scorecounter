# SPEC.md — Score Counter

**Версия:** 1.4
**Целевое устройство:** Redmi Note 8T (Android 11 / API 30, MIUI 12.5, Snapdragon 665, 4 ГБ ОЗУ)  
**Стек:** Kotlin, Jetpack Compose, Material 3, Coroutines, ViewModel + StateFlow, Room, DataStore Preferences, kotlinx.serialization  
**DI:** ручной `AppContainer` (без Hilt/Koin)  
**Сеть:** полностью отсутствует

---

## 1. Архитектура и общие принципы

### 1.1. Слои
```text
ui/         — Composable-экраны, диалоги, ViewModel (StateFlow<UiState>)
domain/     — модели предметной области (Game, Player, HistoryRecord), use-case-функции (без отдельных классов, чтобы не плодить сущности)
data/       — Room (Entity, DAO, Database), DataStore, репозитории
di/         — AppContainer
```

### 1.2. Принципы под целевое устройство
- **Один Activity** (`MainActivity`) + Compose Navigation. Никаких фрагментов.
- **Никаких фоновых сервисов, WorkManager, BroadcastReceiver** — MIUI агрессивно убивает процессы. Всё делается в `viewModelScope`.
- **Анимации — минимальные:** только `AnimatedVisibility` для появления/исчезновения диалогов и `animateItemPlacement` в списке (опционально). Без сложных `AnimatedContent`, `SharedTransition` и т.п.
- **Scoped Storage (API 30):** кастомные аватарки в этой версии **не загружаются** (`customAvatarUri` — поле-заглушка). Если в будущем понадобится — использовать `ActivityResultContracts.PickVisualMedia` (Photo Picker), который на API 30 не требует `READ_EXTERNAL_STORAGE` и возвращает `content://` URI, пригодный для хранения в Room. Никаких `File`-путей и `WRITE_EXTERNAL_STORAGE`.
- **Сохранение после каждого действия:** каждое изменение счёта/игрока пишется в Room в `viewModelScope.launch` (Room сам диспатчит на IO). Никаких «отложенных» сохранений.
- **Лимит 15 игроков** проверяется в ViewModel до добавления.
- **Состав игроков принадлежит игре:** глобального пула профилей нет; игрок = строка `game_players` с `gameId`.
- **Время запуска ≤ 2 с:** БД открывается лениво (`Room.databaseBuilder`), DataStore читается через `Flow`, первый экран показывает `Loading` placeholder, пока грузятся игры.

### 1.3. Ручной DI (`AppContainer`)
```kotlin
class AppContainer(context: Context) {
    val database: AppDatabase by lazy { Room.databaseBuilder(...).build() }
    val gameRepository: GameRepository by lazy { GameRepository(database.gameDao()) }
    val gamePlayerRepository: GamePlayerRepository by lazy { GamePlayerRepository(database.gamePlayerDao()) }
    val historyRepository: HistoryRepository by lazy { HistoryRepository(database.historyDao()) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(context.dataStore) }
}
```
`AppContainer` создаётся в `Application.onCreate()`. ViewModel'и получают зависимости через `ViewModelProvider.Factory` (фабрика внутри каждого ViewModel или общая `viewModelFactory { initializer { ... } }` из `androidx.lifecycle.viewmodel.compose`).

---

## 2. Экраны и навигация

### 2.1. Граф навигации

```text
games  ──────────────► setup/{gameId} ──────────────► counter/{gameId}
  ▲                              ▲                         │
  │                              └──────── «Назад» ────────┤
  │                                                        ├──► history/{gameId}
  │                                                        │        │
  │                                                        │        └──► history/detail/{historyId}
  │                                                        │
  │                                                        └──► settings
  │
  └────────────────── «Завершить игру»
```

Маршруты (String):
| Маршрут | Экран | Аргументы |
|---|---|---|
| `games` | `GameListScreen` | — |
| `setup/{gameId}` | `GameSetupScreen` | `gameId: Long` |
| `counter/{gameId}` | `ScoreCounterScreen` | `gameId: Long` |
| `history/{gameId}` | `HistoryScreen` | `gameId: Long` |
| `history/detail/{historyId}` | `HistoryDetailScreen` | `historyId: Long` |
| `settings` | `SettingsScreen` | — |

Диалоги (`PlayerEditDialog`, `ScoreInputDialog`) — **не маршруты**, а состояние внутри экрана (`remember { mutableStateOf<DialogState?> }`).

### 2.2. Описание экранов

#### 2.2.1. `GameListScreen` (стартовый)
- **ViewModel:** `GameListViewModel` → `StateFlow<GameListUiState>`.
- **UiState:** `Loading` | `Empty` | `Content(games: List<GameSummary>)`.
- **Поведение:**
  - Если список пуст → по центру кнопка «Создать игру».
  - Если есть игры → `LazyColumn` карточек (название, дата последней игры, кол-во игроков). Сверху/снизу FAB «Новая игра».
  - Тап по игре → `setup/{gameId}`.
  - Долгое нажатие + сдвиг карточки влево открывает справа красную кнопку удаления. Нажатие на кнопку → подтверждение → удаление игры (игроки и история удаляются каскадно). Свайп вправо или тап по другой карточке закрывает кнопку. Без долгого нажатия тап по карточке по-прежнему открывает игру.
  - «Создать игру» / «Новая игра» → диалог ввода названия (TextField, кнопки «Отмена» / «Создать»). После создания — сразу `setup/{newGameId}`.
- **Данные:** `games` отсортированы по `lastPlayedAt DESC`.

#### 2.2.2. `GameSetupScreen`
- **ViewModel:** `GameSetupViewModel(gameId)`.
- **UiState:**
  ```kotlin
  data class GameSetupUiState(
      val gameName: String,
      val players: List<GamePlayerEntity>,   // текущий состав этой игры
      val initialScore: Int,                 // поле, применяется к новым игрокам
      val stepSize: Int,
      val started: Boolean,                  // startedAt != null
      val error: String?
  )
  ```
- **Поведение:**
  - Заголовок — название игры.
  - `LazyColumn` — **состав игроков этой игры** (`game_players`). Каждая строка: аватар, имя и `Switch` участия (`isActive`). Тап по строке → `PlayerEditDialog` (Edit) с кнопкой «Удалить». Текущий счёт в настройке **не показывается**: он появляется только на экране счёта после старта.
  - Кнопка «Добавить участника» → `PlayerEditDialog` (Create). При сохранении:
    - проверка лимита: `count(gameId) >= 15` → `Snackbar` «Максимум 15 участников», диалог не сохраняется;
    - иначе создаётся строка `game_players` c `score = initialScore`, `initialScore = initialScore` (текущее значение поля) и `isActive = true`.
  - `Switch` строки меняет `game_players.isActive`. Выключенный игрок остаётся в составе игры и настройке, но не показывается на экране счёта и не попадает в снимок истории.
  - Поля `initialScore` (у новой игры по умолчанию из DataStore, у уже запускавшейся — сохранённое в `games.initialScore`, в том числе после завершения) и `stepSize` (по умолчанию из DataStore) — `OutlinedTextField` с числовым вводом + кнопки −/+. Кнопки −/+ — скруглённые прямоугольники.
    - `initialScore` применяется к **новым** добавляемым игрокам. Изменение поля не переписывает счёт уже добавленных игроков. При нажатии «Начать/Продолжить» значение сохраняется в `games.initialScore` и в DataStore; новые участники, добавленные на экране счёта, и кнопка сброса используют сохранённое значение этой игры.
    - `stepSize` — глобальный, пишется в DataStore (как и в `SettingsScreen`).
  - Кнопка внизу:
    - нет активных игроков (`players.none { it.isActive }`) → disabled, подпись «Начать».
    - `!started` → «Начать»: `GameRepository.startSession(gameId, initialScore)` — одна транзакция: сброс счетов всех игроков игры к `initialScore` и установка `startedAt`, `lastPlayedAt`, `initialScore`. История при этом не создаётся. Переход на `counter/{gameId}`.
    - `started` → «Продолжить»: обновляет `games.lastPlayedAt` и `games.initialScore`, **не сбрасывая** текущие счета, переход на `counter/{gameId}`.
  - Системный back → `games`.

#### 2.2.3. `ScoreCounterScreen`
- **ViewModel:** `ScoreCounterViewModel(gameId)`.
- **UiState:** `Content(gameName, players: List<PlayerUi>, query: String, dialog: DialogState?)`.
- **TopAppBar:**
  - `title = gameName`
  - actions: `+` (открывает `PlayerEditDialog` в режиме Create), `↻` (сброс), `🏁` (Завершить игру), `History` (иконка часов/списка), `⋮` (меню → «Настройки»).
- **Состав:** на экран попадают только активные игроки (`isActive = true`).
- **Адаптивность** (по числу активных игроков):
  - **1 игрок:** карточка на весь экран, фон = `colorHex` игрока, счёт крупный (≈ 112 sp). Боковые `−`/`+` **не показываются**; только нижние `−`/`+` увеличенного размера (высота 208 dp, ширина заполняет доступное место, символ ≈ 96 sp). До краёв экрана и между кнопками — одинаковый отступ 28 dp. Шапка: аватар + имя (тап → `PlayerEditDialog` Edit).
  - **2 игрока:** `Column` из двух карточек стопкой, весом 1 каждая, фон = цвет игрока. В каждой: шапка (аватар, имя), счёт, боковые кнопки `−`/`+` ≈ 80×72 dp.
  - **3–15 игроков:** `LazyColumn`. Сверху `OutlinedTextField` «Search players…» (фильтр по имени, case-insensitive). Строка: аватар (тап → `PlayerEditDialog` Edit), имя, `−` (≥48.dp), счёт, `+` (≥48.dp). Фон строки = `colorHex` игрока.
- **Кнопки `−`/`+`:** во всех раскладках — скруглённые прямоугольники (`RoundedCornerShape(18.dp)`), не круги.
- **Цвет текста/кнопок** на фоне игрока — вычисляется по яркости `colorHex` (`Color.luminance() > 0.5` → тёмный текст, иначе светлый).
- **Действия:**
  - `+`/`−` → `viewModel.changeScore(playerId, +stepSize / -stepSize)` → немедленная запись в Room.
  - Тап по счёту → `ScoreInputDialog` (текущее значение, −/+ на `stepSize`, Save).
  - Тап по аватару/имени → `PlayerEditDialog` (Edit) — тот же диалог, что и при создании, с кнопкой «Удалить».
  - **Удаление игрока** (кнопка в диалоге Edit) → `GamePlayerRepository.removePlayer(playerId)`; игрок исчезает из `game_players`, экран перестраивается (например, 2 → 1 игрок).
  - `↻` «Сбросить счётчики» → **создать снимок истории** (`HistoryEntity` с `playersJson` текущих очков) **и затем** сбросить все `score` к `games.initialScore` — значению, сохранённому для этой игры при «Начать/Продолжить». Остаёмся на экране.
  - `🏁` «Завершить игру» → диалог подтверждения «Завершить игру? Текущие очки сохранятся в историю.» → при подтверждении: одной транзакцией создать снимок истории и снять `games.startedAt` (`NULL`), **не** меняя счета, перейти на `games` (`popBackStack("games", inclusive = false)`). После повторного открытия игры setup показывает «Начать».
  - `+` в TopAppBar → `PlayerEditDialog` (Create) **напрямую**, без промежуточного диалога выбора; лимит 15 проверяется в ViewModel до открытия/сохранения.
  - `History` → `history/{gameId}`.
  - `⋮` → `settings`.
- **Поиск:** `query` хранится в ViewModel (переживает рекомпозицию), фильтрация — в `players.filter { it.name.contains(query, ignoreCase = true) }`.

**Различия кнопок сброса и завершения:**

| Кнопка | История | Счета | Сессия | Навигация |
|---|---|---|---|---|
| `↻` Сбросить счётчики | снимок создаётся | → `games.initialScore` | остаётся активной | остаёмся на `counter` |
| `🏁` Завершить игру | снимок создаётся | не меняются | снимается (`startedAt = NULL`) | → `games` |

#### 2.2.4. `HistoryScreen`
- **ViewModel:** `HistoryViewModel(gameId)`.
- **UiState:** `Loading` | `Empty` | `Content(records: List<HistoryRecordUi>)`.
- **Поведение:** `LazyColumn` записей (дата `finishedAt` в формате `dd.MM.yyyy HH:mm`, название игры, краткий список участников). Тап → `history/detail/{historyId}`. Свайп или иконка корзины → подтверждение → удаление.
- **Данные:** `history` WHERE `gameId = :gameId` ORDER BY `finishedAt DESC`.

#### 2.2.5. `HistoryDetailScreen`
- **ViewModel:** `HistoryDetailViewModel(historyId)`.
- **UiState:** `Content(record: HistoryRecordUi)`.
- **Поведение:** заголовок — название игры и дата; список участников с итоговыми очками (имя, цвет, аватар, счёт). Кнопка удаления в TopAppBar.

#### 2.2.6. `SettingsScreen`
- **ViewModel:** `SettingsViewModel`.
- **UiState:** `Content(stepSize: Int, initialScore: Int)`.
- **Поведение:** два `OutlinedTextField` с числовым вводом + кнопки −/+. Изменения сразу пишутся в DataStore. Кнопка «Назад» — системная.

### 2.3. Диалоги

#### `PlayerEditDialog` — единый для Create и Edit

Один Composable, режим определяется наличием `playerId` (или `mode: Create | Edit`).

**Общие элементы:**
- Верхняя строка:
  - `X` — закрыть без сохранения;
  - **кнопка «Удалить» (корзина)** — видима в режиме Edit, скрыта/disabled в режиме Create;
- Горизонтальный `LazyRow` встроенных аватарок (`R.drawable.avatar_*`), центральная иконка — камера (заглушка, `enabled = false`, тултип «Скоро»);
- `OutlinedTextField` имени;
- Цветовой круг (`Canvas` — `drawCircle` с `Brush.sweepGradient` + обработка тапа по углу/радиусу) и сетка 10 фиксированных оттенков (5 светлых, 5 тёмных). На выбранном — галочка.
- Кнопка «Save».

**Поведение:**
- **Create:**
  - Сохранение → проверка лимита 15 (в ViewModel) → `GamePlayerRepository.addPlayer(gameId, name, colorHex, avatarResId, initialScore)`.
  - `initialScore` берётся из поля `GameSetupScreen` (на `ScoreCounterScreen` — из DataStore `initial_score` как дефолт).
- **Edit:**
  - Открывается по тапу на игрока на `GameSetupScreen` и `ScoreCounterScreen`.
  - Сохранение → `GamePlayerRepository.updatePlayer(playerId, name, colorHex, avatarResId)`.
  - **Удалить** → диалог подтверждения «Удалить игрока из игры?» → «Удалить» → `GamePlayerRepository.removePlayer(playerId)`; закрыть `PlayerEditDialog`.

> `AddPlayerDialog` **удалён**. Кнопка `+` в TopAppBar `ScoreCounterScreen` и «Добавить участника» на `GameSetupScreen` открывают `PlayerEditDialog` в режиме Create.

#### `ScoreInputDialog`
- Поле ввода целого числа (`KeyboardType.Number`, допускается `-`).
- Кнопки `−` / `+` меняют значение на `stepSize`.
- «Save» — применяет; `X` — закрывает без изменений.
- Открывается по тапу на счёт.

#### Диалог подтверждения «Завершить игру»
- Текст: «Завершить игру? Текущие очки сохранятся в историю.»
- Кнопки: «Отмена» / «Завершить».
- При подтверждении: снимок в `history` + `games.startedAt = NULL` одной транзакцией → `popBackStack("games", inclusive = false)`.

---

## 3. Модель данных и локальное хранилище

### 3.1. Room

**База:** `AppDatabase` (version 5, `exportSchema = false`). Миграции 1→2→3→4→5 сохраняют данные: в v2 добавляются профили и история, в v3 профили удаляются и добавляется `games.startedAt`, в v4 — `game_players.isActive`, в v5 — `games.initialScore`.

#### `GameEntity` → `games`
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `name` | `String` | обязательное, не пустое |
| `createdAt` | `Long` | epoch millis |
| `lastPlayedAt` | `Long` | epoch millis, обновляется при старте сессии |
| `startedAt` | `Long?` | `null` — сессия ещё не запускалась или уже завершена; заполняется при нажатии «Начать» на setup и очищается при завершении игры. Используется для различения кнопки «Начать» / «Продолжить» |
| `initialScore` | `Int` | стартовый счёт, сохранённый для игры при «Начать/Продолжить»; источник для сброса и новых участников этой игры |

#### `GamePlayerEntity` → `game_players` (единственная таблица игроков)
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `gameId` | `Long` FK → `games.id` CASCADE | индекс |
| `name` | `String` | |
| `colorHex` | `String` | `#RRGGBB` |
| `avatarResId` | `Int` | `R.drawable.avatar_*` |
| `customAvatarUri` | `String?` | заглушка, всегда `null` в v1 |
| `score` | `Int` | текущий счёт |
| `initialScore` | `Int` | стартовое значение, с которым игрок был добавлен (при сбросе синхронизируется с `games.initialScore`) |
| `isActive` | `Boolean` | участие в текущей партии; по умолчанию `true` |

> Таблица `player_profiles`, поле `profileId`, `PlayerProfileEntity`, `PlayerProfileDao` **удалены**. Глобального пула профилей нет.

#### `HistoryEntity` → `history`
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `gameId` | `Long` FK → `games.id` CASCADE | индекс |
| `gameName` | `String` | денормализация |
| `finishedAt` | `Long` | epoch millis |
| `playersJson` | `String` | `kotlinx.serialization` JSON: `List<HistoryPlayer>` |

```kotlin
@Serializable
data class HistoryPlayer(
    val name: String,
    val colorHex: String,
    val avatarResId: Int,
    val score: Int
)
```

#### DAO (ключевые методы)
- `GameDao`: `observeAll(): Flow<List<GameEntity>>`, `insert(game): Long`, `startSession(id, ts, initialScore)`, `getById(id): GameEntity?`.
- `GamePlayerDao`: `observeByGame(gameId): Flow<List<GamePlayerEntity>>`, `insert(player): Long`, `updateScore(playerId, score)`, `updatePlayer(playerId, name, colorHex, avatarResId)`, `deleteById(playerId)`, `resetScores(gameId, initialScore)` (ставит `score` и `initialScore` всем строкам игры), `countByGame(gameId): Int`, `getByGame(gameId): List<GamePlayerEntity>`.
- `HistoryDao`: `observeByGame(gameId): Flow<List<HistoryEntity>>`, `insert(history): Long`, `deleteById(id)`, `getById(id): HistoryEntity?`.

### 3.2. DataStore Preferences

Файл `settings.preferences_pb`:
| Ключ | Тип | По умолчанию |
|---|---|---|
| `step_size` | `Int` | `1` |
| `initial_score` | `Int` | `0` |

`SettingsRepository`:
```kotlin
val stepSize: Flow<Int>
val initialScore: Flow<Int>
suspend fun setStepSize(value: Int)
suspend fun setInitialScore(value: Int)
```

### 3.3. Семантика `initialScore`

| Где | Что значит | Когда используется |
|---|---|---|
| `settings.initialScore` (DataStore) | значение по умолчанию для поля на `GameSetupScreen` новой игры | подставляется в `OutlinedTextField` при открытии setup новой игры |
| `games.initialScore` (Room) | стартовый счёт конкретной игры | сохраняется при «Начать/Продолжить», показывается в setup игры, которая уже запускалась (включая завершённую), применяется к новым участникам, при сбросе и при новом «Начать» |
| `game_players.initialScore` (Room) | стартовое значение игрока | синхронизируется с `games.initialScore` при сбросе; для сброса больше не используется |

Кнопка сброса читает только `games.initialScore` этой игры и DataStore не изменяет.

### 3.4. Репозитории

- `GameRepository` — CRUD игр, `createGame(name)`, `observeGames()`, `startSession(gameId, initialScore)` (транзакция: сброс счетов игроков + установка `startedAt`, `lastPlayedAt`, `initialScore`), `continueSession(gameId, initialScore)` (обновляет `lastPlayedAt` и `initialScore`, счета не меняет).
- `GamePlayerRepository` — `observePlayers(gameId)`, `observeActivePlayers(gameId)`, `addPlayer(gameId, name, colorHex, avatarResId, initialScore): Long` (создаёт одну строку; `score = initialScore`), `updatePlayer(playerId, name, colorHex, avatarResId)`, `setActive(playerId, isActive)`, `removePlayer(playerId)`, `changeScore(playerId, delta)`, `setScore(playerId, score)`, `resetAll(gameId)` (транзакция: снимок активных + `resetScores(gameId, game.initialScore)`), `finishSession(gameId)` (транзакция: снимок активных + `games.startedAt = NULL`, счета не меняются), `count(gameId)`.
- `HistoryRepository` — `snapshot(gameId, gameName, players)`, `observeByGame(gameId)`, `delete(id)`, `get(id)`.
- `SettingsRepository` — см. выше.
- `ProfileRepository` — **удалён**.

> **Важно:** `resetAll` выполняется в одной транзакции Room (`database.withTransaction { ... }`): сначала вставка `HistoryEntity`, потом `resetScores(gameId, game.initialScore)`. Завершение игры (`finishSession`) тоже транзакционно: вставка `HistoryEntity` + `games.startedAt = NULL`, счета не трогаются. Старт новой сессии (`startSession`) транзакционно сбрасывает счета игроков и устанавливает `startedAt`; история не создаётся.

---

## 4. Пошаговый план реализации (по одному экрану за итерацию)

### Итерация 0 — Каркас проекта
- Gradle-модуль `app`, `compileSdk 34`, `minSdk 26`, `targetSdk 34`.
- Зависимости: Compose BOM, Material3, Navigation Compose, Lifecycle ViewModel Compose, Room (runtime, ktx, compiler через KSP), DataStore Preferences, kotlinx.serialization.
- `Application` + `AppContainer`.
- `MainActivity` с `NavHost` и пустым `GameListScreen`-заглушкой.
- **Готово, если:** debug APK собирается и запускается на Redmi Note 8T, показывает пустой экран.

### Итерация 1 — Слой данных
- Все Entity, DAO, `AppDatabase`, `SettingsRepository`, репозитории. Таблицы: `games` (с `startedAt`), `game_players` (без `profileId`), `history`. `player_profiles` **не создаётся**.
- Юнит-тест (или ручная проверка через `Room.inMemoryDatabaseBuilder`) на: создание игры, добавление игрока в игру, изменение счёта, снимок истории, сброс по `games.initialScore`.
- **Готово, если:** тесты/проверка проходят, БД создаётся, DataStore читается.

### Итерация 2 — `GameListScreen`
- `GameListViewModel`, `GameListUiState`, `GameListScreen`.
- Диалог создания игры, переход на `setup/{gameId}`.
- **Готово, если:** можно создать игру, она появляется в списке после перезапуска, тап ведёт на setup-заглушку.

### Итерация 3 — `GameSetupScreen`
- `GameSetupViewModel`, экран состава игры (`LazyColumn` `game_players`) + «Добавить участника» → `PlayerEditDialog` (Create); тап по строке → `PlayerEditDialog` (Edit); лимит 15; поля `initialScore`/`stepSize`; кнопка «Начать»/«Продолжить» по `startedAt`.
- Создание `game_players` при добавлении участника (одна строка на игрока); `GameRepository.startSession(gameId, initialScore)` при старте; переход на `counter/{gameId}` без удаления меню игры из стека.
- **Готово, если:** можно добавлять/редактировать/удалять участников игры, задать параметры, начать сессию; лимит 15 соблюдается; данные переживают перезапуск; кнопка переключается «Начать» → «Продолжить» после старта.

### Итерация 4 — `ScoreCounterScreen` (базовый, 3–15 игроков)
- `ScoreCounterViewModel`, `ScoreCounterUiState`.
- `LazyColumn` строк с аватаром, именем, `−`, счётом, `+`; фон строки = цвет игрока; контрастный текст.
- Поле поиска.
- `−`/`+` меняют счёт на `stepSize` и пишут в Room.
- **Готово, если:** счета меняются, сохраняются после перезапуска, поиск фильтрует, 15 игроков не тормозят.

### Итерация 5 — `ScoreCounterScreen` (адаптив 1 и 2 игроков)
- Условный рендер: активных игроков `1` → полноэкранный блок; `2` → две карточки стопкой; иначе — список из итерации 4.
- Для 1 игрока боковые кнопки скрыты, нижние увеличены (высота 208 dp, ширина до краёв экрана с отступом 28 dp); для списка кнопки ≥ 48.dp. Все `−`/`+` — скруглённые прямоугольники.
- **Готово, если:** при 1/2/3+ игроках экран перестраивается корректно, кнопки нужного размера, текст читаем.

### Итерация 6 — `PlayerEditDialog`
- Единый диалог Create/Edit: X, корзина (только в режиме Edit), `LazyRow` аватарок с камерой-заглушкой, TextField имени, цветовой круг Canvas + сетка 10 оттенков с галочкой, Save.
- В режиме Edit: кнопка «Удалить» → подтверждение → `removePlayer(playerId)`; игрок исчезает из `game_players` (глобальных профилей нет).
- **Готово, если:** изменения имени/цвета/аватарки сохраняются и отражаются на экране подсчёта и setup; удаление убирает игрока из текущей игры; лимит 15 соблюдается при создании.

### Итерация 7 — `ScoreInputDialog` + сброс + завершение + `+` в TopAppBar
- Диалог ручного ввода счёта (−/+ на `stepSize`, Save, X).
- Кнопка «Сбросить счётчики» (`↻`): снимок в `history` + `resetAll(gameId)` → счета = `games.initialScore`, остаёмся на экране.
- Кнопка «Завершить игру» (`🏁`): диалог подтверждения → снимок в `history` + снятие активной сессии → счета не меняются → возврат на `games`; повторное открытие игры показывает «Начать».
- `+` в TopAppBar → `PlayerEditDialog` (Create) напрямую, лимит 15.
- **Готово, если:** ручной ввод работает; сброс создаёт запись истории и сбрасывает счета к `games.initialScore`; завершение создаёт запись истории, не меняет счета, снимает активную сессию и возвращает на список игр; после завершения игра открывается с кнопкой «Начать», причём «Начать» сбрасывает счета, а «Продолжить» — нет; добавление игрока соблюдает лимит.

### Итерация 8 — `HistoryScreen` + `HistoryDetailScreen`
- `HistoryViewModel`, список записей для игры, удаление, переход к деталям.
- `HistoryDetailViewModel`, детальный просмотр, удаление.
- **Готово, если:** история показывает только записи выбранной игры, детали открываются, удаление работает, JSON-снимок парсится корректно.

### Итерация 9 — `SettingsScreen`
- `SettingsViewModel`, два поля с −/+ и сохранением в DataStore.
- **Готово, если:** изменение `stepSize`/`initialScore` влияет на новые сессии и на кнопки в `ScoreInputDialog`.

### Итерация 10 — Полировка и приёмка
- Проверка всех критериев приёмки.
- Проверка в авиарежиме.
- Проверка времени запуска ≤ 2 с (cold start на Redmi Note 8T).
- Проверка отсутствия сетевых разрешений в `AndroidManifest.xml` (нет `INTERNET`).
- Сборка debug APK, установка на устройство.
- **Готово, если:** все критерии приёмки выполнены, состав игроков хранится в игре, удаление из диалога убирает игрока только из текущей игры, лимит 15 соблюдается, «Завершить игру» создаёт запись истории без сброса счетов и возвращает на список игр.

---

## 5. Замечания по реализации под MIUI / Android 11

- **Разрешения:** в манифесте `android.permission.INTERNET` **отсутствует**; никаких `READ/WRITE_EXTERNAL_STORAGE`. Для кастомных аватарок в будущем — Photo Picker (без разрешений).
- **Process death:** ViewModel'и восстанавливают состояние из Room/DataStore при пересоздании; `SavedStateHandle` не обязателен, т.к. всё уже в БД. `query` поиска можно сохранять в `SavedStateHandle`.
- **Батарея:** нет `WakeLock`, нет `AlarmManager`, нет `ForegroundService`.
- **Память:** `LazyColumn` с ключами (`key = { it.id }`), без вложенных тяжёлых `Canvas` в списке (цветовой круг — только в диалоге).
- **Анимации:** `AnimatedVisibility` для диалогов, `Crossfade` для смены адаптивного layout (по `players.size`), без `AnimatedContent` с большими деревьями.
- **Шрифты:** системные, без кастомных `FontFamily` (экономия памяти).
- **Темы:** `dynamicColor = false` (Material3 baseline), поддержка `isSystemInDarkTheme()`.

---

## 6. Зафиксированные решения

1. **Состав игроков принадлежит игре.** Глобального пула профилей нет; `player_profiles` отсутствует; игрок = строка `game_players` с `gameId`.
2. **Единый `PlayerEditDialog`** для создания и редактирования; кнопка «Удалить» доступна в режиме Edit и удаляет игрока из текущей игры.
3. **История:** запись создаётся двумя кнопками — «Сбросить счётчики» (`↻`, снимок + сброс, остаёмся на экране) и «Завершить игру» (`🏁`, снимок без сброса, возврат на `games`).
4. **Повторный вход на `setup`** для активной игры (`startedAt != null`) — кнопка «Продолжить», счета не сбрасываются. После её завершения (`startedAt = NULL`) — кнопка «Начать», и старт новой сессии сбрасывает счета к `games.initialScore`.
5. **Кастомные аватарки** — не реализуются в v1; `customAvatarUri` зарезервировано, иконка камеры `enabled = false`.
6. **`initialScore`:** DataStore — дефолт поля на setup новой игры; `games.initialScore` — сохранённое стартовое значение конкретной игры, источник для сброса и новых участников. Сброс читает `games.initialScore`.
7. **Навигация со счёта:** «Назад» и системный back возвращают в меню этой игры (`setup/{gameId}`), а не в список игр; «Завершить игру» ведёт на `games`.
8. **Имена:** для пустых полей имени игрока и названия игры клавиатура открывается в верхнем регистре; после ввода первого символа переключается в обычный регистр.
