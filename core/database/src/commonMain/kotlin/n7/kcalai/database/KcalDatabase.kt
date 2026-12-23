package n7.kcalai.database

import androidx.room.AutoMigration
import androidx.room.DeleteTable
import androidx.room.migration.AutoMigrationSpec
import androidx.room.Database
import androidx.room.ConstructedBy
import androidx.room.RoomDatabaseConstructor
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

@Database(
    entities = [
        DiaryEntryEntity::class,
        UserFoodEntity::class,
        CachedProductEntity::class,
        ContributionEntity::class,
        DailyGoalEntity::class,
        BodyMetricEntity::class,
        SuggestionEventEntity::class,
        PortionSampleEntity::class,
        RankerWeightEntity::class,
        RankerStateEntity::class,
        MealGapDismissEntity::class,
        PlanDeclineEntity::class,
        MascotMessageEntity::class,
        MascotProfileEntity::class,
        TextEmbeddingEntity::class,
        PeerOfferEntity::class,
        SentOfferEntity::class,
        WebClientEntity::class,
        WalkEntity::class,
        DishPartEntity::class,
        EntryPartEntity::class,
    ],
    version = KCAL_DB_VERSION,
    exportSchema = true,
    autoMigrations = [
        // Сообщения и профиль персонажей — только новые таблицы, дневник не трогается.
        AutoMigration(from = 4, to = 5),
        // Кэш отпечатков для поиска по смыслу — новая таблица, остальное не трогается.
        AutoMigration(from = 5, to = 6),
        // Ответ на вопрос персонажа — новый столбец, у сказанного раньше он пуст.
        AutoMigration(from = 6, to = 7),
        // Клетчатка — новые столбцы; у записанного раньше она неизвестна, а не ноль.
        AutoMigration(from = 7, to = 8),
        // Предложения соседа — новая таблица, дневник не трогается.
        AutoMigration(from = 8, to = 9),
        // Клетчатка во вкладах — новый столбец; у старых вкладов она неизвестна.
        AutoMigration(from = 9, to = 10),
        // Браузеры, пущенные в дневник, — новая таблица, дневник не трогается.
        AutoMigration(from = 10, to = 11),
        // Сколько держать страницу дневника — новый столбец профиля, у всех — пять минут.
        AutoMigration(from = 11, to = 12),
        // Прогулки по беговой дорожке — новая таблица, дневник не трогается.
        AutoMigration(from = 12, to = 13),
        // Скрыть сообщение персонажа корзинкой — новый столбец, у сказанного раньше он пуст.
        AutoMigration(from = 13, to = 14),
        // Убрать корзинкой просьбу браузера и предложение соседа — новые столбцы, у прежних пусты.
        AutoMigration(from = 14, to = 15),
        // Цель шагов и рост в профиле — новые столбцы, пока не заданы — пусты.
        AutoMigration(from = 15, to = 16),
        // Состав своих блюд — новая таблица; блюдо само — строка своих продуктов, дневник не трогается.
        AutoMigration(from = 16, to = 17),
        // Состав отдельной записи блюда — новая таблица; у прежних записей он берётся из блюда.
        AutoMigration(from = 17, to = 18),
        // Убранный из записи блюда продукт — отметкой, чтобы вернуть его тапом; у прежних — не убран.
        AutoMigration(from = 18, to = 19),
        // Своё короткое имя продукта для ленты — новый столбец, у прежних записей его нет.
        AutoMigration(from = 19, to = 20),
        // Короткое имя у своих продуктов, кэша сети и вкладов — новые столбцы, у прежних его нет.
        AutoMigration(from = 20, to = 21),
        // Фольга своих блюд — новая таблица (попробовали и откатили, см. specs/2026-12-03-dish-foil-todo.md).
        AutoMigration(from = 21, to = 22),
        // Фольгу откатили — её таблица уходит; блюда и дневник не трогаются.
        AutoMigration(from = 22, to = 23, spec = DropDishLook::class),
        // Состав блюда в предложении соседа — новый столбец, у прежних предложений его нет.
        AutoMigration(from = 23, to = 24),
        // Отказ от подсказки остатка дня — новая таблица, дневник не трогается.
        AutoMigration(from = 24, to = 25),
        // Отправленная еда и ответ на неё — новая таблица и столбцы; у прежних предложений отвечать некому.
        AutoMigration(from = 25, to = 26),
    ],
)
@ConstructedBy(KcalDatabaseConstructor::class)
abstract class KcalDatabase : RoomDatabase() {
    abstract fun diaryDao(): DiaryDao
    abstract fun userFoodDao(): UserFoodDao
    abstract fun cachedProductDao(): CachedProductDao
    abstract fun contributionDao(): ContributionDao
    abstract fun goalDao(): GoalDao
    abstract fun bodyMetricDao(): BodyMetricDao
    abstract fun personalDao(): PersonalDao
    abstract fun mascotDao(): MascotDao
    abstract fun semanticDao(): SemanticDao
    abstract fun peerOfferDao(): PeerOfferDao
    abstract fun sentOfferDao(): SentOfferDao
    abstract fun webClientDao(): WebClientDao
    abstract fun walkDao(): WalkDao
    abstract fun dishDao(): DishDao
}

/** Версия схемы базы. Константой — её читают тесты обновления и выгрузки схемы. */
const val KCAL_DB_VERSION = 26

/** Реализацию для каждой платформы генерирует Room. */
@Suppress("KotlinNoActualForExpect")
expect object KcalDatabaseConstructor : RoomDatabaseConstructor<KcalDatabase> {
    override fun initialize(): KcalDatabase
}

/**
 * Общая для платформ настройка: платформа даёт только builder с путём к файлу.
 *
 * Тот же bundled-драйвер, что и у справочника: системный SQLite на части
 * устройств собран без FTS5, и полагаться на него нельзя.
 *
 * Обновление базы — только миграциями. Приложение в Google Play, и в базе
 * дневник людей: «пересоздать при смене версии» стирало бы его у каждого,
 * кто обновился, молча и навсегда. Забытая миграция теперь падает громко,
 * ещё у разработчика. Как менять схему:
 *
 * 1. поднять [KCAL_DB_VERSION];
 * 2. добавить в `@Database` `autoMigrations = [AutoMigration(from = N, to = N + 1)]`
 *    или, если Room сам не справится (переименование, перенос данных),
 *    написать `Migration` и передать её в `addMigrations`;
 * 3. собрать модуль — схема новой версии появится в `schemas/` — и закоммитить её.
 *
 * Стирается база только при понижении версии: через Google Play его не бывает,
 * а разработчику, поставившему старую сборку поверх новой, лучше чистая база,
 * чем падение на старте.
 */
internal fun RoomDatabase.Builder<KcalDatabase>.configured(): KcalDatabase =
    setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
        .build()

/** Таблица фольги блюд — была в версии 22, фольгу откатили. */
@DeleteTable(tableName = "dish_look")
class DropDishLook : AutoMigrationSpec
