package com.roto.core

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Guards the landing page under `site/`: the page and its card image must exist, every section
 * marker (`<div class="section-marker" id="NAME"></div>`) must carry one of the known ids, each at
 * most once, and every relative link and image must point at an existing file. The check takes a
 * repository root, so it is tested against crafted directories as well as the real checkout.
 */
class LandingPageTest {

    private val allowedIds = setOf(
        "hero", "problem", "audience", "how-it-works", "timeline", "spec-example",
        "features", "compare", "dogfood", "quick-start", "faq", "final-cta",
    )

    private val marker = Regex("""<div\s+class="section-marker"\s+id="([^"]*)"\s*>\s*</div>""")

    /**
     * HTML comments and fenced code blocks: what looks like a link inside one is not a link. A backtick
     * fence has no further backtick on its line; with one, the line starts an inline code span.
     */
    private val hidden = Regex(
        """<!--[\s\S]*?-->|^[ \t]*(`{3,}(?=[^`\n]*$)|~{3,})[\s\S]*?(?:^[ \t]*\1[`~]*[ \t]*$|\z)""",
        RegexOption.MULTILINE,
    )

    /** The ways to write a link target; the one group that matches holds the target. */
    private val targets = listOf(
        // Inline link or image: `](target "title")` or `](<target>)`.
        Regex("""]\(\s*(?:<([^<>\n]*)>|((?:[^\s()]|\([^\s()]*\))+))"""),
        // Reference definition: `[label]: target`; `[^label]:` is a footnote.
        Regex("""^ {0,3}\[[^]^][^]]*]:[ \t]*(?:<([^<>\n]*)>|(\S+))""", RegexOption.MULTILINE),
        // HTML attribute.
        Regex("""\s(?:src|href)="([^"]*)""""),
    )

    /** A URI scheme, a root or protocol-relative path, or an in-page anchor. */
    private val notRelative = Regex("""^(?:[a-zA-Z][a-zA-Z0-9+.-]*:|/|#)""")

    /** Lists what is wrong with the landing page under [root]; empty when it is fine. */
    private fun problems(root: Path): List<String> {
        val site = root.resolve("site")
        val landing = site.resolve("landing.md")
        val problems = mutableListOf<String>()
        if (!site.resolve("card.png").exists()) problems += "missing site/card.png"
        if (!landing.exists()) return problems + "missing site/landing.md"

        val text = landing.readText()
        val ids = marker.findAll(text).map { it.groupValues[1] }.toList()
        problems += ids.filter { it !in allowedIds }.distinct().map { "unknown section marker id: '$it'" }
        problems += ids.filter { it in allowedIds }.groupingBy { it }.eachCount()
            .filterValues { it > 1 }.keys.sorted().map { "duplicate section marker id: '$it'" }
        problems += brokenLinks(site, text)
        return problems
    }

    /** The relative targets of [text] that name nothing under [site], in document order. */
    private fun brokenLinks(site: Path, text: String): List<String> {
        val visible = hidden.replace(text, "")
        return targets.flatMap { it.findAll(visible) }
            .sortedBy { it.range.first }
            .map { match -> match.groups.drop(1).firstNotNullOf { it }.value }
            .distinct()
            .filterNot { notRelative.containsMatchIn(it) }
            .filterNot { site.resolve(it.substringBefore('#').substringBefore('?')).exists() }
            .map { "broken link: '$it'" }
    }

    private fun site(landing: String?, card: Boolean = true, body: (Path) -> Unit) {
        val root = Files.createTempDirectory("roto-landing")
        try {
            root.resolve("site").createDirectories()
            if (landing != null) root.resolve("site/landing.md").writeText(landing)
            if (card) root.resolve("site/card.png").writeText("png")
            body(root)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    private fun div(id: String) = """<div class="section-marker" id="$id"></div>"""

    @Test
    fun `the repository landing page is fine`() {
        assertEquals(emptyList(), problems(Path.of("..")))
    }

    @Test
    fun `a page with every known marker once is fine`() = site(allowedIds.joinToString("\n") { div(it) }) {
        assertEquals(emptyList(), problems(it))
    }

    @Test
    fun `a page without markers is fine`() = site("placeholder\n") {
        assertEquals(emptyList(), problems(it))
    }

    @Test
    fun `a missing landing page is reported`() = site(landing = null) {
        assertEquals(listOf("missing site/landing.md"), problems(it))
    }

    @Test
    fun `a missing card image is reported`() = site("text\n", card = false) {
        assertEquals(listOf("missing site/card.png"), problems(it))
    }

    @Test
    fun `an unknown marker id is reported`() = site("${div("hero")}\n${div("pricing")}\n") {
        assertEquals(listOf("unknown section marker id: 'pricing'"), problems(it))
    }

    @Test
    fun `a duplicate marker id is reported`() = site("${div("faq")}\n${div("hero")}\n${div("faq")}\n") {
        assertEquals(listOf("duplicate section marker id: 'faq'"), problems(it))
    }

    @Test
    fun `missing relative images and links are reported once each, in document order`() = site(
        """
        ![shot](shots/hero.png "Hero")
        Read [the guide](<user guide.md>) or [![logo](logo.svg)](docs/start.md#top).
        <img src="img/loop.gif"> <a href="faq.html?lang=en">FAQ</a>
        [notes]: notes.md
        ![shot again](shots/hero.png)
        """.trimIndent(),
    ) {
        val targets = listOf(
            "shots/hero.png", "user guide.md", "logo.svg", "docs/start.md#top",
            "img/loop.gif", "faq.html?lang=en", "notes.md",
        )
        assertEquals(targets.map { target -> "broken link: '$target'" }, problems(it))
    }

    @Test
    fun `an inline triple backtick span at the start of a line does not open a fence`() = site(
        """
        ```roto``` renders a profile.
        ![shot](missing.png)
        """.trimIndent(),
    ) {
        assertEquals(listOf("broken link: 'missing.png'"), problems(it))
    }

    @Test
    fun `existing, external, absolute and hidden targets are not reported`() = site(
        """
        ![card](card.png) [card](<card.png> 'Card') <img src="card.png?v=2#top">
        [releases](https://example.com/releases) [mail](mailto:someone@example.com)
        [top](#hero) [home](/projects/) <a href="//example.com/page">page</a>
        [card]: card.png
        <!-- SCREENSHOT ![soon](missing-in-comment.png)
        <img src="missing-in-comment.gif"> -->
        ```markdown
        ![example](missing-in-fence.png)
        ```
          ~~~
          [example]: missing-in-tilde-fence.md
          ~~~
        """.trimIndent(),
    ) {
        assertEquals(emptyList(), problems(it))
    }
}
