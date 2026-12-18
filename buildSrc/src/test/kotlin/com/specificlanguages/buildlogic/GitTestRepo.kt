package com.specificlanguages.buildlogic

import java.io.File

/** Shared git-repository fixture helper for `buildSrc` task tests. */
internal class GitTestRepo(val root: File) {
    fun git(vararg args: String): String {
        val process =
            ProcessBuilder("git", *args)
                .directory(root)
                .redirectErrorStream(true)
                .apply { environment().keys.removeIf { it.startsWith("GIT_") } }
                .start()
        val output = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { output }
        return output
    }

    fun init(branch: String? = null) {
        if (branch != null) git("init", "-b", branch) else git("init")
        git("config", "user.name", "Test")
        git("config", "user.email", "test@example.invalid")
        git("config", "commit.gpgsign", "false")
        git("config", "tag.gpgsign", "false")
    }

    fun write(path: String, content: String) {
        root.resolve(path).apply {
            parentFile.mkdirs()
            writeText(content)
        }
    }

    fun read(path: String): String = root.resolve(path).readText()

    fun commit(message: String = "Fixture") {
        git("add", ".")
        git("commit", "-m", message)
    }
}
