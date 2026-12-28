package com.zxhhyj.music

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

// Read the same merged Compose semantics as Android, without an Android test runner.
// Re-query after every suspension. A recomposition can replace the previous node.
internal class ComposeControls(private val owner: SemanticsOwner) {
    private fun nodes() = owner.getAllSemanticsNodes(mergingEnabled = true).filter {
        it.layoutInfo.isAttached && it.layoutInfo.isPlaced && !it.boundsInRoot.isEmpty
    }

    private val SemanticsNode.tag get() = config.getOrNull(SemanticsProperties.TestTag)
    private val SemanticsNode.enabled get() = SemanticsProperties.Disabled !in config
    private fun SemanticsNode.hasText(text: String) =
        config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true

    // Only log control ids and action names, never editable field values.
    fun describe() = nodes().joinToString(" ") {
        val actions = it.config.map { entry -> entry.key.name }.filter {
            it in listOf("OnClick", "SetText", "ScrollBy", "ScrollToIndex")
        }
        "${it.id}:${it.tag.orEmpty()}$actions"
    }

    suspend fun await(name: String, ready: () -> Boolean) {
        check(withTimeoutOrNull(90_000L) {
            while (!ready()) delay(150)
            true
        } == true) { "Timed out waiting for $name" }
    }

    private suspend fun find(name: String, matches: (SemanticsNode) -> Boolean): SemanticsNode {
        var match: SemanticsNode? = null
        await("one visible $name") {
            match = nodes().singleOrNull(matches)
            match != null
        }
        return checkNotNull(match)
    }

    suspend fun waitTag(tag: String) = find(tag) { it.tag == tag }
    suspend fun waitGone(tag: String) = await("dismiss $tag") { nodes().none { it.tag == tag } }
    suspend fun waitSelected(tag: String) = find("selected $tag") {
        it.tag == tag && it.config.getOrNull(SemanticsProperties.Selected) == true
    }

    suspend fun waitText(text: String) = await(text) { nodes().any { it.hasText(text) } }

    private suspend fun click(name: String, matches: (SemanticsNode) -> Boolean) {
        val node = find("enabled button $name") {
            it.enabled && SemanticsActions.OnClick in it.config && matches(it)
        }
        check(node.config[SemanticsActions.OnClick].action?.invoke() == true) { "Rejected click on $name" }
    }

    suspend fun clickTag(tag: String) = click(tag) { it.tag == tag }
    suspend fun clickText(text: String) = click(text) { it.hasText(text) }
    suspend fun clickDescription(label: String) = click(label) {
        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
    }

    suspend fun clickSongMenu(title: String) = click("song-menu for $title") { node ->
        node.tag == "song-menu" && generateSequence(node.parent) { it.parent }.any { it.hasText(title) }
    }

    suspend fun fillLogin(email: String, password: String) {
        suspend fun fill(secret: Boolean, value: String) {
            val node = find(if (secret) "password" else "email") {
                it.enabled && SemanticsActions.SetText in it.config &&
                    (SemanticsProperties.Password in it.config) == secret
            }
            check(node.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(value)) == true)
        }
        fill(false, email)
        fill(true, password)
    }

    suspend fun scrollToUpload() {
        val list = waitTag("account-list")
        val index = list.config[SemanticsProperties.IndexForKey]("cloud")
        check(index >= 0 && list.config[SemanticsActions.ScrollToIndex].action?.invoke(index) == true)
        waitTag("cloud-upload")
    }
}
