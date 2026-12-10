package dev.marzahn.gloriana.ui.rendering.web.snapshots

import dev.marzahn.gloriana.ui.rendering.tree.RenderTree

internal object SnapshotScriptDetector {
  private val EventHandlerAttributes: Set<String> = setOf(
    "onanimationend",
    "onanimationiteration",
    "onanimationstart",
    "onbeforeinput",
    "onbeforeunload",
    "onblur",
    "oncancel",
    "oncanplay",
    "onchange",
    "onclick",
    "onclose",
    "oncontextmenu",
    "oncopy",
    "oncut",
    "ondblclick",
    "ondrag",
    "ondragend",
    "ondragenter",
    "ondragleave",
    "ondragover",
    "ondragstart",
    "ondrop",
    "onended",
    "onerror",
    "onfocus",
    "onfocusin",
    "onfocusout",
    "onformdata",
    "onhashchange",
    "oninput",
    "oninvalid",
    "onkeydown",
    "onkeypress",
    "onkeyup",
    "onload",
    "onloadeddata",
    "onloadedmetadata",
    "onloadstart",
    "onmessage",
    "onmousedown",
    "onmouseenter",
    "onmouseleave",
    "onmousemove",
    "onmouseout",
    "onmouseover",
    "onmouseup",
    "onpaste",
    "onpause",
    "onplay",
    "onplaying",
    "onpointercancel",
    "onpointerdown",
    "onpointerenter",
    "onpointerleave",
    "onpointermove",
    "onpointerout",
    "onpointerover",
    "onpointerup",
    "onpopstate",
    "onreset",
    "onresize",
    "onscroll",
    "onselect",
    "onsubmit",
    "ontoggle",
    "ontouchcancel",
    "ontouchend",
    "ontouchmove",
    "ontouchstart",
    "ontransitionend",
    "onunload",
    "onwheel",
  )

  fun containsScript(tree: RenderTree): Boolean =
    tree.freshBody().getAllElements().any { element ->
      element.normalName() == "script" ||
        element.attributes().any { attr -> isEventHandlerAttribute(attr.key) }
    }

  fun isEventHandlerAttribute(name: String): Boolean =
    name.lowercase() in EventHandlerAttributes
}
