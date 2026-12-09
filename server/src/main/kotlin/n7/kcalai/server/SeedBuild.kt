package n7.kcalai.server

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Собирает справочник из опубликованного. Блокирует до конца; итог — что сказать человеку, сбой — исключение. */
fun interface SeedBuilder {
    fun build(): String
}

/**
 * Сборка справочника с кнопки панели: одна за раз, в фоне, итог виден панели.
 * Опубликованное после начала последней удачной сборки ещё ждёт следующей.
 */
class SeedBuildJob(
    private val builder: SeedBuilder,
    private val launch: (() -> Unit) -> Unit = { block -> thread(isDaemon = true, name = "seed-build") { block() } },
    private val now: () -> Long = System::currentTimeMillis,
) {
    enum class Phase { IDLE, RUNNING, DONE, FAILED }

    data class State(val phase: Phase, val message: String? = null, val finishedAt: Long? = null)

    @Volatile
    var state = State(Phase.IDLE)
        private set

    /** С какого времени опубликованное уже в справочнике; `null` — с кнопки в этот запуск не собирали. */
    @Volatile
    var builtFrom: Long? = null
        private set

    /** `false` — сборка уже идёт. */
    @Synchronized
    fun start(): Boolean {
        if (state.phase == Phase.RUNNING) return false
        val startedAt = now()
        state = State(Phase.RUNNING)
        launch {
            state = try {
                val message = builder.build()
                builtFrom = startedAt
                State(Phase.DONE, message, now())
            } catch (error: Exception) {
                State(Phase.FAILED, error.message ?: error.toString(), now())
            }
        }
        return true
    }
}

/**
 * Настоящая сборка — скриптами из `tools/builddb` того же репозитория, где лежит сервер:
 * выгрузить опубликованное, собрать и положить `seed.db` в приложение и на сервер,
 * закоммитить файлы справочника. Релиз собирается из чистой копии репозитория:
 * без коммита он ушёл бы со старым справочником.
 */
class RepoSeedBuilder(private val repo: File, private val serverDb: File) : SeedBuilder {

    override fun build(): String {
        val tools = File(repo, "tools/builddb")
        exec(tools, PYTHON, "server_extract.py", serverDb.absolutePath)
        exec(tools, PYTHON, "build_seed.py", "--install")

        if (exec(repo, "git", "status", "--porcelain", "--", *COMMITTED).isBlank()) {
            return "В справочнике уже всё опубликованное — следующий релиз выйдет с ним."
        }
        return try {
            exec(repo, "git", "commit", "--only", "-m", "chore(fooddb): справочник с опубликованным из панели", "--", *COMMITTED)
            "Справочник собран и закоммичен. Телефоны с приложением докачают его сами, " +
                "а следующий релиз выйдет уже с новыми данными."
        } catch (error: IllegalStateException) {
            "Справочник собран, телефоны докачают его сами. Закоммитить не вышло — закоммить " +
                "${COMMITTED.joinToString()} до релиза, иначе он уйдёт со старым справочником.\n${error.message}"
        }
    }

    private fun exec(dir: File, vararg command: String): String {
        val process = ProcessBuilder(*command).directory(dir).redirectErrorStream(true).apply {
            environment()["PYTHONUTF8"] = "1"
            environment()["PYTHONIOENCODING"] = "utf-8"
        }.start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
        if (!process.waitFor(30, TimeUnit.MINUTES)) {
            process.destroyForcibly()
            error("${command.drop(1).first()}: не закончил за 30 минут")
        }
        check(process.exitValue() == 0) {
            "${command.take(2).joinToString(" ")} упал:\n" + output.lines().takeLast(15).joinToString("\n").trim()
        }
        return output
    }

    companion object {
        /** Что коммитится после сборки: выгрузка с сервера и сам справочник в приложении. */
        private val COMMITTED = arrayOf(
            "tools/builddb/data/server_products.csv",
            "app/src/main/assets/seed.db",
            "app/src/main/assets/seed.db.sha256",
        )

        private val PYTHON = System.getenv("KCAL_PYTHON")
            ?: if (System.getProperty("os.name").startsWith("Windows")) "python" else "python3"

        /**
         * Сборщик, если сервер запущен из репозитория: данные в `server/data`, скрипты в `tools/builddb`.
         * `KCAL_REPO` — корень репозитория, если данные лежат в другом месте.
         */
        fun near(dataDir: File): RepoSeedBuilder? {
            val repo = System.getenv("KCAL_REPO")?.let(::File) ?: dataDir.absoluteFile.parentFile?.parentFile ?: return null
            if (!File(repo, "tools/builddb/build_seed.py").isFile || !File(repo, ".git").exists()) return null
            return RepoSeedBuilder(repo.canonicalFile, File(dataDir, "kcal-server.db"))
        }
    }
}
