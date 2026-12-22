package com.roto.app

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Text scan of `src/main` for the rules of `docs/ui-guidelines.md`: spacing and sizes only through
 * `Tokens.kt`, colours only through `Theme.kt` (or a view of a project's own palette), the five type
 * roles, buttons that start with a verb, and modifier keys only through `Shortcut.kt`. Button labels that
 * are not string literals, and font sizes or weights set outside the five roles (the help pane styles its
 * own text), are out of scope.
 */
class UiConventionsTest {
    private val sources: Map<String, String> = Files.walk(Path.of("src/main/kotlin")).use { paths ->
        paths.filter { it.toString().endsWith(".kt") }.toList()
            .associate { it.fileName.toString() to Files.readString(it) }
    }

    @Test
    fun `sources are found`() {
        assertTrue(sources.containsKey("Tokens.kt"))
    }

    @Test
    fun `no dp literal outside Tokens`() = assertClean(sources) { name, text -> dpLiterals(name, text) }

    @Test
    fun `no Color constructor outside the theme and palette views`() =
        assertClean(sources) { name, text -> colorConstructors(name, text) }

    @Test
    fun `only the five type roles are used`() = assertClean(sources) { _, text -> unknownTypeRoles(text) }

    @Test
    fun `every button label starts with a listed verb`() = assertClean(sources) { _, text -> buttonLabelsOffList(text) }

    @Test
    fun `modifier keys are read only in Shortcut`() = assertClean(sources) { name, text -> modifierKeys(name, text) }

    @Test
    fun `dp rule flags a literal and spares Tokens and computed sizes`() {
        assertEquals(listOf("8.dp"), dpLiterals("A.kt", "Modifier.padding(8.dp)"))
        assertEquals(listOf("0.5.dp"), dpLiterals("A.kt", "val x = 0.5.dp"))
        assertEquals(emptyList(), dpLiterals("Tokens.kt", "val xs = 4.dp"))
        assertEquals(emptyList(), dpLiterals("A.kt", "Modifier.size((width * zoom).dp)"))
    }

    @Test
    fun `colour rule flags a constructor outside its files`() {
        assertEquals(listOf("Color("), colorConstructors("A.kt", "background(Color(0xFF112233))"))
        assertEquals(emptyList(), colorConstructors("Theme.kt", "Color(0xFF112233)"))
        assertEquals(emptyList(), colorConstructors("WizardColoursScreen.kt", "Color(colour)"))
        assertEquals(emptyList(), colorConstructors("A.kt", "SolidColor(Color.Black)"))
    }

    @Test
    fun `type role rule flags a role outside the table`() {
        assertEquals(listOf("headlineSmall"), unknownTypeRoles("style = MaterialTheme.typography.headlineSmall"))
        assertEquals(emptyList(), unknownTypeRoles("style = MaterialTheme.typography.titleLarge"))
    }

    @Test
    fun `button rule flags a label that is not a verb`() {
        val handoff = """Button(onClick = go) { Text("Handoff and publish") }"""
        assertEquals(listOf("Handoff and publish"), buttonLabelsOffList(handoff))
        assertEquals(listOf("Cheese"), buttonLabelsOffList("""PrimaryButton("Cheese", go)"""))
        assertEquals(listOf("Trims"), buttonLabelsOffList("""TextButton(onClick = go) { Text("Trims") }"""))
        assertEquals(emptyList(), buttonLabelsOffList("""OutlinedButton(onClick = go) { Text("Import video…") }"""))
        assertEquals(emptyList(), buttonLabelsOffList("""Text("Models: 3")"""))
        val lambda = """Button(onClick = { go() }) { Text("Flipbook") }"""
        assertEquals(listOf("Flipbook"), buttonLabelsOffList(lambda))
        val branches = """TextButton(onClick = { go() }) { Text(if (done) "Render again" else "Models") }"""
        assertEquals(listOf("Models"), buttonLabelsOffList(branches))
        val template = """OutlinedButton(onClick = go) { Text("Models ${'$'}{n}") }"""
        assertEquals(listOf("Models"), buttonLabelsOffList(template))
        assertEquals(emptyList(), buttonLabelsOffList("""OutlinedButton(onClick = go) { Text("Publish ${'$'}{n}") }"""))
    }

    @Test
    fun `key rule flags a modifier read outside Shortcut`() {
        assertEquals(listOf("isCtrlPressed"), modifierKeys("A.kt", "if (event.isCtrlPressed) save()"))
        assertEquals(listOf("isMetaPressed"), modifierKeys("A.kt", "event.isMetaPressed"))
        assertEquals(emptyList(), modifierKeys("Shortcut.kt", "event.isCtrlPressed"))
    }

    private fun assertClean(files: Map<String, String>, rule: (String, String) -> List<String>) {
        val found = files.toSortedMap().flatMap { (name, text) -> rule(name, text).map { "$name: $it" } }
        assertEquals(emptyList(), found)
    }
}

private val DP_LITERAL = Regex("""\d+(?:\.\d+)?\.dp\b""")
private val COLOR_CONSTRUCTOR = Regex("""(?<![\w.])Color\(""")
private val TYPE_ROLE = Regex("""typography\.(\w+)""")
private val LABEL_BUTTON = Regex("""\b(?:PrimaryButton|OutlinedAction|TextAction)\(""")
private val TEXT_BUTTON = Regex("""\b(?:Button|OutlinedButton|TextButton)\(""")
private val TEXT_CALL = Regex("""\s*\{\s*Text\(""")
private val STRING_LITERAL = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")
private val MODIFIER_KEY = Regex("""isCtrlPressed|isMetaPressed""")

private val TYPE_ROLES = setOf("titleLarge", "titleMedium", "bodyLarge", "bodyMedium", "bodySmall")
private val COLOUR_FILES = setOf("Theme.kt", "FlipbookPane.kt", "WizardColoursScreen.kt")

/** First words of the buttons the guidelines allow: a verb, or one of the fixed exit words. */
private val VERBS = setOf(
    "Add", "Back", "Cancel", "Choose", "Clear", "Close", "Copy", "Create", "Dismiss", "Done", "Draw", "Edit", "Export",
    "Hand", "Hide", "Import", "Keep", "Next", "Open", "Pair", "Publish", "Remove", "Rename", "Render", "Reset",
    "Save", "Seed", "Set", "Show", "Suggest", "Trim", "Undo", "Unpair",
)

private fun dpLiterals(name: String, text: String): List<String> =
    if (name == "Tokens.kt") emptyList() else DP_LITERAL.findAll(text).map { it.value }.toList()

private fun colorConstructors(name: String, text: String): List<String> =
    if (name in COLOUR_FILES) emptyList() else COLOR_CONSTRUCTOR.findAll(text).map { it.value }.toList()

private fun unknownTypeRoles(text: String): List<String> =
    TYPE_ROLE.findAll(text).map { it.groupValues[1] }.filter { it !in TYPE_ROLES }.toList()

private fun buttonLabelsOffList(text: String): List<String> =
    (
        labelArguments(text, LABEL_BUTTON, firstArgument = true) +
            labelArguments(text, TEXT_BUTTON, firstArgument = false)
        )
        .map { it.trim() }
        .filter { it.first().isLetter() && it.takeWhile(Char::isLetter) !in VERBS }

/**
 * The leading text of every string literal in the label of each call [call] opens. A template
 * (`"Publish ${'$'}n"`) counts up to its first `$`, and both branches of an `if` count. A label that starts with a mark
 * (a state glyph) is skipped, and so is a button whose Text is not a literal at all.
 */
private fun labelArguments(text: String, call: Regex, firstArgument: Boolean): List<String> =
    call.findAll(text).flatMap { match ->
        val close = closingParen(text, match.range.last)
        val label = if (firstArgument) {
            text.substring(match.range.last + 1, close)
        } else {
            val text2 = TEXT_CALL.matchAt(text, close + 1) ?: return@flatMap emptySequence()
            text.substring(text2.range.last + 1, closingParen(text, text2.range.last))
        }
        STRING_LITERAL.findAll(label).map { it.groupValues[1].substringBefore('$') }.filter { it.isNotBlank() }
            .let { if (firstArgument) it.take(1) else it }
    }.toList()

private fun closingParen(text: String, open: Int): Int {
    var depth = 0
    var inString = false
    var i = open
    while (i < text.length) {
        val c = text[i]
        when {
            inString && c == '\\' -> i++
            c == '"' -> inString = !inString
            inString -> Unit
            c == '(' -> depth++
            c == ')' -> if (--depth == 0) return i
        }
        i++
    }
    return text.length - 1
}

private fun modifierKeys(name: String, text: String): List<String> =
    if (name == "Shortcut.kt") emptyList() else MODIFIER_KEY.findAll(text).map { it.value }.toList()
