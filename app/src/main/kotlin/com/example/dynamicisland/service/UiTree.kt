package com.example.dynamicisland.service

import android.graphics.Rect
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

/** One node of a `uiautomator dump` XML document. */
data class UiNode(
    val index: Int,
    val parent: Int,
    val text: String,
    val desc: String,
    val cls: String,
    val pkg: String,
    val clickable: Boolean,
    val checkable: Boolean,
    val checked: Boolean,
    val scrollable: Boolean,
    val enabled: Boolean,
    val bounds: Rect
) {
    val centerX: Int get() = bounds.centerX()
    val centerY: Int get() = bounds.centerY()
    val label: String get() = if (text.isNotBlank()) text else desc
}

/**
 * Parses and searches the UI hierarchy dumped by `uiautomator dump`.
 * Package-agnostic on purpose: it works with com.android.settings, com.android.phone and
 * any vendor Settings package (com.vivo.*, com.iqoo.*, ...) because the active window of the
 * dump is used as-is, only our own overlay and SystemUI are ignored.
 */
object UiTree {
    private const val SELF_PACKAGE = "com.example.dynamicisland"
    private val BOUNDS = Regex("""\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]""")

    fun parse(xml: String): List<UiNode> {
        val nodes = ArrayList<UiNode>()
        val stack = ArrayList<Int>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "node") {
                    val parent = if (stack.isEmpty()) -1 else stack[stack.size - 1]
                    val idx = nodes.size
                    nodes.add(
                        UiNode(
                            index = idx,
                            parent = parent,
                            text = parser.getAttributeValue(null, "text") ?: "",
                            desc = parser.getAttributeValue(null, "content-desc") ?: "",
                            cls = parser.getAttributeValue(null, "class") ?: "",
                            pkg = parser.getAttributeValue(null, "package") ?: "",
                            clickable = parser.getAttributeValue(null, "clickable") == "true",
                            checkable = parser.getAttributeValue(null, "checkable") == "true",
                            checked = parser.getAttributeValue(null, "checked") == "true",
                            scrollable = parser.getAttributeValue(null, "scrollable") == "true",
                            enabled = parser.getAttributeValue(null, "enabled") != "false",
                            bounds = parseBounds(parser.getAttributeValue(null, "bounds"))
                        )
                    )
                    stack.add(idx)
                } else if (event == XmlPullParser.END_TAG && parser.name == "node") {
                    if (stack.isNotEmpty()) stack.removeAt(stack.size - 1)
                }
                event = parser.next()
            }
        } catch (_: Throwable) {
            // Truncated / malformed dump: keep whatever was parsed so far.
        }
        return nodes
    }

    private fun parseBounds(raw: String?): Rect {
        val m = BOUNDS.find(raw ?: "") ?: return Rect()
        return Rect(
            m.groupValues[1].toInt(),
            m.groupValues[2].toInt(),
            m.groupValues[3].toInt(),
            m.groupValues[4].toInt()
        )
    }

    fun normalize(s: String): String =
        s.trim().lowercase().replace(" ", "").replace("\u00a0", "").replace("\u3000", "")

    private fun usable(n: UiNode): Boolean =
        n.pkg != SELF_PACKAGE &&
            n.pkg != "com.android.systemui" &&
            n.bounds.width() > 0 &&
            n.bounds.height() > 0

    fun matches(n: UiNode, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        if (n.text.contains(q, ignoreCase = true) || n.desc.contains(q, ignoreCase = true)) return true
        val qn = normalize(q)
        return normalize(n.text).contains(qn) || normalize(n.desc).contains(qn)
    }

    private fun ancestorChain(nodes: List<UiNode>, idx: Int, maxDepth: Int = 16): List<Int> {
        val chain = ArrayList<Int>(maxDepth)
        var cur = idx
        var guard = 0
        while (cur >= 0 && cur < nodes.size && guard++ < maxDepth) {
            chain.add(cur)
            cur = nodes[cur].parent
        }
        return chain
    }

    fun isDescendant(nodes: List<UiNode>, child: Int, ancestor: Int): Boolean =
        ancestorChain(nodes, child).drop(1).contains(ancestor)

    private fun isClickableOrInsideClickable(nodes: List<UiNode>, idx: Int): Boolean =
        ancestorChain(nodes, idx).any { nodes[it].clickable }

    /** Finds a clickable row/text containing [query]. Prefers the smallest matching node. */
    fun findClickableText(nodes: List<UiNode>, query: String, exclude: Set<Int> = emptySet()): Int? {
        if (query.isBlank()) return null
        var best = -1
        var bestArea = Long.MAX_VALUE
        for (i in nodes.indices) {
            val n = nodes[i]
            if (i in exclude || !n.enabled || !usable(n)) continue
            if (!matches(n, query)) continue
            if (!isClickableOrInsideClickable(nodes, i)) continue
            val area = n.bounds.width().toLong() * n.bounds.height().toLong()
            if (area < bestArea) {
                bestArea = area
                best = i
            }
        }
        return if (best >= 0) best else null
    }

    /**
     * Finds the best candidate for a network option (e.g. "5G" / "4G").
     * Scoring:
     *  - exact text "5G"                                  -> 100
     *  - starts with "5G" (e.g. "5G/4G/3G/2G (auto)")      -> high
     *  - contains "5G" and not the other key ("5G only")  -> medium
     *  - mentions both keys but does not start with key   -> rejected (e.g. "5G/4G/3G/2G" is not a 4G option)
     */
    fun findOption(
        nodes: List<UiNode>,
        key: String,
        otherKey: String,
        exclude: Set<Int> = emptySet()
    ): Int? {
        val k = normalize(key)
        if (k.isEmpty()) return null
        val o = normalize(otherKey)
        var best = -1
        var bestScore = -1
        for (i in nodes.indices) {
            val n = nodes[i]
            if (i in exclude || !n.enabled || !usable(n)) continue
            var score = -1
            for (raw in listOf(n.text, n.desc)) {
                if (raw.isBlank()) continue
                val t = normalize(raw)
                if (!t.contains(k)) continue
                val sc = when {
                    t == k -> 100
                    t.startsWith(k) -> 90 - minOf(t.length - k.length, 25)
                    o.isNotEmpty() && t.contains(o) -> 5
                    else -> 70 - minOf(t.length - k.length, 25)
                }
                if (sc > score) score = sc
            }
            if (score > bestScore) {
                bestScore = score
                best = i
            }
        }
        return if (bestScore >= 45) best else null
    }

    /** Finds the node whose text/desc equals [label] (ignoring case), else first containing it. */
    fun findByText(nodes: List<UiNode>, label: String): Int? {
        val q = label.trim()
        if (q.isEmpty()) return null
        var containsIdx = -1
        for (i in nodes.indices) {
            val n = nodes[i]
            if (!n.enabled || !usable(n)) continue
            if (n.text.trim().equals(q, ignoreCase = true) || n.desc.trim().equals(q, ignoreCase = true)) {
                return i
            }
            if (containsIdx < 0 && (n.text.contains(q, ignoreCase = true) || n.desc.contains(q, ignoreCase = true))) {
                containsIdx = i
            }
        }
        return if (containsIdx >= 0) containsIdx else null
    }

    /**
     * Finds the checkable widget (RadioButton, Switch, CheckedTextView...) belonging to the row
     * of node [idx]: the clickable container itself, something inside it, or the row's switch.
     */
    fun associatedCheckable(nodes: List<UiNode>, idx: Int): Int? {
        val n = nodes.getOrNull(idx) ?: return null
        var container = idx
        var cur = idx
        var guard = 0
        while (guard++ < 16) {
            val c = nodes[cur]
            if (c.clickable) {
                container = cur
                break
            }
            if (c.parent < 0) break
            cur = c.parent
        }
        if (nodes[container].checkable) return container
        for (i in nodes.indices) {
            if (nodes[i].checkable && isDescendant(nodes, i, container)) return i
        }
        cur = idx
        guard = 0
        while (cur >= 0 && guard++ < 16) {
            if (nodes[cur].checkable) return cur
            cur = nodes[cur].parent
        }
        val parent = nodes[container].parent
        if (parent >= 0) {
            for (i in nodes.indices) {
                if (nodes[i].parent == parent && nodes[i].checkable) return i
            }
        }
        return null
    }

    fun checkedState(nodes: List<UiNode>, idx: Int): Boolean? =
        associatedCheckable(nodes, idx)?.let { nodes[it].checked }

    /** True when the row of [idx] is a Switch / CheckBox style toggle (not a radio list entry). */
    fun isSwitchRow(nodes: List<UiNode>, idx: Int): Boolean {
        val chk = associatedCheckable(nodes, idx) ?: return false
        val cls = nodes[chk].cls.lowercase()
        return cls.contains("switch") || cls.contains("togglebutton") || cls.contains("checkbox")
    }
}
