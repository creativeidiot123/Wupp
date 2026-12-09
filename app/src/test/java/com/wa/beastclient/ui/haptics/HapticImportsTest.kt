package com.wa.beastclient.ui.haptics

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Screens must use Wupp's buttons, switches, menu items and ripple (ui/haptics), not Material's,
 * or those taps lose their haptic tick. Only the wrappers themselves may call Material's.
 */
class HapticImportsTest {

    private val wrapped = listOf(
        "Button", "FilledTonalButton", "OutlinedButton", "TextButton", "IconButton",
        "FloatingActionButton", "SmallFloatingActionButton", "ExtendedFloatingActionButton",
        "Switch", "Checkbox", "RadioButton", "FilterChip", "DropdownMenuItem", "Surface", "Card", "ripple"
    ).joinToString("|")

    private val materialUse = Regex(
        """^import androidx\.compose\.material3\.($wrapped)$|androidx\.compose\.material3\.($wrapped)\(""",
        RegexOption.MULTILINE
    )

    @Test
    fun screensUseTheTickingVersions() {
        val sources = File("src/main/java")
        assertTrue("run from the app module", sources.isDirectory)
        val offenders = sources.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && !it.invariantSeparatorsPath.contains("/ui/haptics/") }
            .flatMap { file ->
                materialUse.findAll(file.readText()).map { "${file.name}: ${it.value.trim()}" }
            }
            .toList()
        assertTrue(
            "Import these from com.wa.beastclient.ui.haptics instead (they add the tap tick):\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty()
        )
    }
}
