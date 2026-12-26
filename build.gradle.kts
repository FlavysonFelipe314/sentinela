plugins {
    id("com.android.application") version "9.0.1" apply false
    id("org.jetbrains.kotlin.jvm") version "2.4.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.0" apply false
}

// Caminhos longos quebram o build no Windows (limite de 260 caracteres).
// Defina SENTINELA_BUILD_DIR para uma pasta curta se o projeto estiver em um caminho profundo.
System.getenv("SENTINELA_BUILD_DIR")?.let { base ->
    allprojects { layout.buildDirectory.set(file("$base/${if (path == ":") "root" else name}")) }
}
