// Roda no computador a mesma análise de APK do celular. A avaliação do LLM está em nuvem.py.
plugins { id("org.jetbrains.kotlin.jvm"); application }
kotlin { jvmToolchain(21) }
dependencies { implementation(project(":core")) }
application { mainClass.set("dev.sentinela.bench.AppsKt") }
