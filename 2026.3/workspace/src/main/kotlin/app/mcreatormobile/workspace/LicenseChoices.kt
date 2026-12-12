package app.mcreatormobile.workspace

/** Licenses offered by the "Choose" button of the workspace form. The id is what is written to the mod (SPDX id, as mods.toml expects); the full name is only shown next to it. Any other text can still be typed. */
object LicenseChoices {
    class Choice(val id: String, val fullName: String)

    val choices: List<Choice> = listOf(
        Choice("All Rights Reserved", "All Rights Reserved"),
        Choice("MIT", "MIT License"),
        Choice("AFL-3.0", "Academic Free License 3.0"),
        Choice("GPL-3.0", "GNU General Public License 3.0"),
        Choice("LGPL-3.0", "GNU Lesser General Public License 3.0"),
        Choice("Apache-2.0", "Apache License 2.0"),
        Choice("BSD-3-Clause", "BSD 3-Clause License"),
        Choice("MPL-2.0", "Mozilla Public License 2.0"),
        Choice("CC0-1.0", "Creative Commons Zero 1.0 (public domain)"),
        Choice("Unlicense", "The Unlicense (public domain)"),
        Choice("CC-BY-4.0", "Creative Commons Attribution 4.0"),
        Choice("CC-BY-NC-4.0", "Creative Commons Attribution-NonCommercial 4.0"),
    )
    val all: List<String> = choices.map { it.id }
}
