package dev.marzahn.gloriana.ui.rendering.web.document

import com.fleeksoft.ksoup.Ksoup
import dev.marzahn.gloriana.ui.rendering.tree.RenderTree
import dev.marzahn.gloriana.ui.rendering.tree.RenderTreeResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WebDocumentTest {
  private fun treeOf(html: String): RenderTree =
    assertIs<RenderTreeResult.Parsed>(RenderTree.parseHtml(html)).tree

  @Test
  fun headersCarryTheExactCspAndDnsPrefetchControl() {
    val origin = WebDocument.ASSET_ORIGIN
    val expectedCsp =
      "default-src 'none'; " +
        "script-src 'unsafe-inline'; " +
        "style-src 'unsafe-inline' $origin; " +
        "img-src $origin data:; " +
        "font-src $origin; " +
        "media-src $origin; " +
        "connect-src 'none'; " +
        "frame-src 'none'; " +
        "child-src 'none'; " +
        "object-src 'none'; " +
        "base-uri 'none'; " +
        "form-action 'none'"

    assertEquals("https://assets.gloriana.invalid", WebDocument.ASSET_ORIGIN)
    assertEquals("https://assets.gloriana.invalid/document.html", WebDocument.DOCUMENT_URL)
    assertEquals(expectedCsp, WebDocument.Headers["Content-Security-Policy"])
    assertEquals("off", WebDocument.Headers["X-DNS-Prefetch-Control"])
    assertEquals(2, WebDocument.Headers.size)
  }

  @Test
  fun everyForbiddenElementIsRemovedBeforeLoad() {
    val html = """
      <div id="keep">Visible</div>
      <iframe src="https://evil.invalid/frame"></iframe>
      <IFRAME src="https://evil.invalid/upper"></IFRAME>
      <frame src="https://evil.invalid/legacy"></frame>
      <object data="https://evil.invalid/obj"><embed src="https://evil.invalid/nested"></object>
      <embed src="https://evil.invalid/embed">
      <link rel="dns-prefetch" href="https://evil.invalid">
      <link rel="preconnect" href="https://evil.invalid">
      <link rel="stylesheet" href="https://evil.invalid/a.css">
      <meta http-equiv="refresh" content="0;url=https://evil.invalid">
      <base href="https://evil.invalid/">
      <noscript><meta http-equiv="refresh" content="0;url=https://evil.invalid/ns"></noscript>
      <template><iframe src="https://evil.invalid/tpl"></iframe></template>
    """.trimIndent()
    val tree = treeOf(html)
    val page = WebDocument.build(tree)
    val parsed = Ksoup.parse(page.html)

    listOf("iframe", "frame", "object", "embed", "link", "meta", "base").forEach { tag ->
      assertTrue(parsed.select(tag).isEmpty(), "Expected <$tag> to be removed")
    }
    assertEquals("Visible", parsed.selectFirst("#keep")?.text())
    assertTrue(tree.document.select("iframe").isNotEmpty())
  }

  @Test
  fun remoteImageUrlsAreRewrittenToTheAssetOriginAndDeduplicated() {
    val html = """
      <img id="a" src="https://cdn.example.com/scene.png" alt="Scene">
      <img id="a-dup" src="https://cdn.example.com/scene.png">
      <img id="proto" src="//cdn.example.com/relative.webp">
      <img id="srcset" srcset="https://cdn.example.com/w_100,c_fill/a.png 1x, https://cdn.example.com/b.png 2x">
      <picture><source id="pic" srcset="https://cdn.example.com/hero.avif 1200w"></picture>
      <input id="img-input" type="image" src="https://cdn.example.com/button.png">
      <svg><image id="svg-img" href="https://cdn.example.com/icon.png"></image></svg>
      <div id="inline-bg" style="background-image: url('https://cdn.example.com/bg.png')"></div>
      <style>.panel { background: url("https://cdn.example.com/panel.png") no-repeat; }</style>
    """.trimIndent()

    val page = WebDocument.build(treeOf(html))
    val parsed = Ksoup.parse(page.html)

    val aSrc = parsed.selectFirst("#a")!!.attr("src")
    val aDupSrc = parsed.selectFirst("#a-dup")!!.attr("src")
    assertEquals(aSrc, aDupSrc)
    assertTrue(aSrc.startsWith("${WebDocument.ASSET_ORIGIN}/remote-images/"))
    assertEquals("https://cdn.example.com/scene.png", page.remoteImages[aSrc])

    val protoSrc = parsed.selectFirst("#proto")!!.attr("src")
    assertEquals("https://cdn.example.com/relative.webp", page.remoteImages[protoSrc])

    val srcset = parsed.selectFirst("#srcset")!!.attr("srcset")
    assertFalse(srcset.contains("cdn.example.com"))
    assertTrue(srcset.contains(" 1x, "))
    assertTrue(srcset.endsWith(" 2x"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/w_100,c_fill/a.png"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/b.png"))

    val sourceSrcset = parsed.selectFirst("#pic")!!.attr("srcset")
    assertFalse(sourceSrcset.contains("cdn.example.com"))
    assertTrue(sourceSrcset.endsWith(" 1200w"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/hero.avif"))

    val inputSrc = parsed.selectFirst("#img-input")!!.attr("src")
    assertEquals("https://cdn.example.com/button.png", page.remoteImages[inputSrc])

    val svgHref = parsed.selectFirst("#svg-img")!!.attr("href")
    assertEquals("https://cdn.example.com/icon.png", page.remoteImages[svgHref])

    val inlineStyle = parsed.selectFirst("#inline-bg")!!.attr("style")
    assertFalse(inlineStyle.contains("cdn.example.com"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/bg.png"))

    val styleCss = parsed.selectFirst("style")!!.data()
    assertFalse(styleCss.contains("cdn.example.com"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/panel.png"))
  }

  @Test
  fun dataUrisRelativePathsAndAssetOriginUrlsAreNotRegisteredAsRemote() {
    val html = """
      <img id="data" src="data:image/png;base64,iVBORw0KGgo=">
      <img id="rel" src="/local/pic.png">
      <img id="forged" src="https://assets.gloriana.invalid/remote-images/0">
    """.trimIndent()

    val page = WebDocument.build(treeOf(html))
    val parsed = Ksoup.parse(page.html)

    assertTrue(page.remoteImages.isEmpty)
    assertEquals("data:image/png;base64,iVBORw0KGgo=", parsed.selectFirst("#data")!!.attr("src"))
    assertEquals("/local/pic.png", parsed.selectFirst("#rel")!!.attr("src"))
    assertEquals("https://assets.gloriana.invalid/remote-images/0", parsed.selectFirst("#forged")!!.attr("src"))
  }

  @Test
  fun remoteFontsImportsCommentsAndScriptsAreNeverRewritten() {
    val cssComment = "/" + "* background: url('https://example.invalid/commented.png'); *" + "/"
    val html = """
      <style>
        @import url("https://example.invalid/extra.css");
        @import
          url("https://example.invalid/multiline.css");
        @font-face {
          font-family: 'RemoteFixtureFont';
          src: url('https://example.invalid/fixture-font.woff2') format('woff2');
        }
        $cssComment
        .card { background-image: url('https://cdn.example.com/ok.png'); }
      </style>
      <script src="https://example.invalid/fixture-script.js"></script>
    """.trimIndent()

    val page = WebDocument.build(treeOf(html))
    val parsed = Ksoup.parse(page.html)
    val css = parsed.selectFirst("style")!!.data()

    assertEquals(1, page.remoteImages.size)
    assertEquals("https://cdn.example.com/ok.png", page.remoteImages.remoteUrls().single())
    assertTrue(css.contains("https://example.invalid/fixture-font.woff2"))
    assertTrue(css.contains("https://example.invalid/extra.css"))
    assertTrue(css.contains("https://example.invalid/multiline.css"))
    assertTrue(css.contains("https://example.invalid/commented.png"))
    assertEquals("https://example.invalid/fixture-script.js", parsed.selectFirst("script")!!.attr("src"))
  }

  @Test
  fun videoPosterLegacyBackgroundSvgRefsAndImageSetStringsAreRewritten() {
    val html = """
      <video id="vid" poster="https://cdn.example.com/poster.jpg"></video>
      <table id="tbl" background="https://cdn.example.com/table-bg.png">
        <tr><td id="cell" background="https://cdn.example.com/cell-bg.png">Hi</td></tr>
      </table>
      <svg>
        <filter><feImage id="fe" href="https://cdn.example.com/filter.png"></feImage></filter>
        <use id="u" xlink:href="https://cdn.example.com/sprite.png"></use>
      </svg>
      <div id="set-inline" style="background-image: image-set('https://cdn.example.com/set1.png' 1x, 'https://cdn.example.com/set2.png' 2x)"></div>
      <style>
        .hero { background-image: -webkit-image-set("https://cdn.example.com/hero1.webp" 1x, "https://cdn.example.com/hero2.webp" 2x); }
        .hex { background-image: url('https:\2f\2f cdn.example.com/escaped.png'); }
      </style>
    """.trimIndent()

    val page = WebDocument.build(treeOf(html))
    val parsed = Ksoup.parse(page.html)

    assertEquals("https://cdn.example.com/poster.jpg", page.remoteImages[parsed.selectFirst("#vid")!!.attr("poster")])
    assertEquals(
      "https://cdn.example.com/table-bg.png",
      page.remoteImages[parsed.selectFirst("#tbl")!!.attr("background")],
    )
    assertEquals(
      "https://cdn.example.com/cell-bg.png",
      page.remoteImages[parsed.selectFirst("#cell")!!.attr("background")],
    )
    assertEquals("https://cdn.example.com/filter.png", page.remoteImages[parsed.selectFirst("#fe")!!.attr("href")])
    assertEquals("https://cdn.example.com/sprite.png", page.remoteImages[parsed.selectFirst("#u")!!.attr("xlink:href")])
    assertFalse(parsed.selectFirst("#set-inline")!!.attr("style").contains("cdn.example.com"))
    assertFalse(parsed.selectFirst("style")!!.data().contains("cdn.example.com"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/set1.png"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/set2.png"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/hero1.webp"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/hero2.webp"))
    assertTrue(page.remoteImages.remoteUrls().contains("https://cdn.example.com/escaped.png"))
  }
}
