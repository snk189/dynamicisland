package com.example.dynamicisland.automation

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

object NodeFinder {
    fun findAllNodesByTextRecursive(
        node: AccessibilityNodeInfo?,
        text: String,
        result: MutableList<AccessibilityNodeInfo>
    ) {
        if (node == null) return
        val nodeText = node.text?.toString() ?: ""
        val contentDesc = node.contentDescription?.toString() ?: ""
        val hintText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            node.hintText?.toString() ?: ""
        } else {
            ""
        }

        if (nodeText.contains(text, ignoreCase = true) ||
            contentDesc.contains(text, ignoreCase = true) ||
            hintText.contains(text, ignoreCase = true)
        ) {
            result.add(node)
        }

        for (i in 0 until node.childCount) {
            findAllNodesByTextRecursive(node.getChild(i), text, result)
        }
    }

    fun findNodeByText(root: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val nativeNodes = root.findAccessibilityNodeInfosByText(text)
        if (!nativeNodes.isNullOrEmpty()) {
            return nativeNodes.first()
        }
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        findAllNodesByTextRecursive(root, text, nodes)
        return nodes.firstOrNull()
    }

    fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) return current
            current = current.parent
        }
        return null
    }

    fun findScrollableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isScrollable) return current
            current = current.parent
        }
        return null
    }
}
