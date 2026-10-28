package com.shellrs.android.describe

import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.core.Credential
import com.shellrs.core.CredentialKind
import com.shellrs.core.Dependents

// What the questions before deleting say goes with what is deleted, in the desktop's words.

/** `null` for a host nothing depends on. */
fun Describe.deletingHost(dependents: Dependents): String? {
    val sentences = mutableListOf<String>()
    if (dependents.forwards > 0u) {
        sentences += Words.count(R.plurals.deleting_host_forwards, dependents.forwards.toInt())
    }
    if (dependents.jumpUsers > 0u) {
        sentences += Words.count(R.plurals.deleting_host_jump_users, dependents.jumpUsers.toInt())
    }
    return joined(sentences)
}

/** `null` for an empty group nothing depends on. */
fun Describe.deletingGroup(dependents: Dependents): String? {
    val items = mutableListOf<String>()
    if (dependents.hosts > 0u) {
        items += Words.count(R.plurals.deleting_group_hosts, dependents.hosts.toInt())
    }
    if (dependents.subgroups > 0u) {
        items += Words.count(R.plurals.deleting_group_subgroups, dependents.subgroups.toInt())
    }
    val sentences = mutableListOf<String>()
    when (items.size) {
        2 -> sentences += w(R.string.deleting_group_both, items[0], items[1])
        1 -> sentences += w(R.string.deleting_group_one, items[0])
    }
    if (dependents.forwards > 0u) {
        sentences += Words.count(R.plurals.deleting_group_forwards, dependents.forwards.toInt())
    }
    if (dependents.jumpUsers > 0u) {
        sentences += Words.count(R.plurals.deleting_group_jump_users, dependents.jumpUsers.toInt())
    }
    return joined(sentences)
}

/** `null` for a credential no host uses. */
fun Describe.deletingCredential(credential: Credential, usedBy: Int): String? {
    if (usedBy <= 0) {
        return null
    }
    return when (credential.kind) {
        CredentialKind.PASSWORD -> Words.count(R.plurals.deleting_credential_password, usedBy)
        CredentialKind.KEY, CredentialKind.AGENT -> Words.count(R.plurals.deleting_credential_key, usedBy)
    }
}

/**
 * Sentences one after another: Chinese ones end in 。 and follow straight on, English ones take
 * a space between.
 */
private fun joined(sentences: List<String>): String? {
    if (sentences.isEmpty()) {
        return null
    }
    return sentences.fold("") { text, sentence ->
        if (text.lastOrNull()?.let { it.code < 128 } == true) "$text $sentence" else text + sentence
    }
}
