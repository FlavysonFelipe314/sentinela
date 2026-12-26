package dev.sentinela.core.apps

import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask

/** Uma tarefa demorada por vez: quem pede enquanto ela roda espera e recebe o mesmo resultado, em vez de começar outra. */
class SingleRun<T> {
    private var task: FutureTask<T>? = null

    fun run(block: () -> T): T {
        val (t, mine) = synchronized(this) { task?.let { it to false } ?: (FutureTask(block).also { task = it } to true) }
        if (mine) try { t.run() } finally { synchronized(this) { task = null } }
        return try { t.get() } catch (e: ExecutionException) { throw e.cause ?: e }
    }
}
