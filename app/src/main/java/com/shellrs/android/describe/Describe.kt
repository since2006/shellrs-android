package com.shellrs.android.describe

import com.shellrs.android.R
import com.shellrs.android.app.Words
import com.shellrs.core.AgentProblem
import com.shellrs.core.AlgorithmKind
import com.shellrs.core.AuthError
import com.shellrs.core.ChangeKind
import com.shellrs.core.ChannelError
import com.shellrs.core.ConnectError
import com.shellrs.core.CoreException
import com.shellrs.core.CredentialProblem
import com.shellrs.core.Failure
import com.shellrs.core.FailureLink
import com.shellrs.core.ForwardProblem
import com.shellrs.core.HostProblem
import com.shellrs.core.IoKind
import com.shellrs.core.KeyProblem
import com.shellrs.core.KnownHostsError
import com.shellrs.core.MissingCredential
import com.shellrs.core.ProxyError
import com.shellrs.core.RouteFailure
import com.shellrs.core.SecretProblem
import com.shellrs.core.SshException
import com.shellrs.core.StoreException
import com.shellrs.core.StoreFailure

/**
 * The core's failures in the user's language: the core has none of its own words. Worded as
 * the desktop words them (its locales/ssh.yml).
 *
 * The `when`s name every case, with no `else`: when the core adds one, this stops compiling
 * until it has words.
 */
object Describe {
    /**
     * Every link of [failure], outermost first, joined as the desktop joins them, up to one that
     * says the rest in a sentence of its own.
     */
    fun failure(failure: Failure): String = chain(failure.links)

    /** [links] in words, joined with 「: 」, up to one that says the rest. */
    fun chain(links: List<FailureLink>): String {
        val text = mutableListOf<String>()
        for (index in links.indices) {
            val first = links[index]
            text += link(first, links.subList(index + 1, links.size))
            if (saysTheRest(first)) {
                break
            }
        }
        return text.joinToString(": ")
    }

    /**
     * The first link of [failure], as the desktop shows a transfer's question, notice or note: one
     * that says the rest takes it along.
     */
    fun firstLink(failure: Failure): String {
        val first = failure.links.firstOrNull() ?: return ""
        return link(first, failure.links.drop(1))
    }

    /** Why the core would not open. */
    fun core(error: Throwable): String {
        if (error !is CoreException) {
            return error.message ?: error.toString()
        }
        return when (error) {
            is CoreException.DataFolderInUse -> w(R.string.core_data_folder_in_use)
            is CoreException.DataFolder -> w(R.string.core_data_folder, error.detail)
            is CoreException.DatabaseNewer -> w(R.string.core_database_newer)
            is CoreException.DatabaseTooOld -> w(R.string.core_database_too_old)
            is CoreException.Database -> w(R.string.core_database, error.detail)
            is CoreException.Internal -> error.detail
        }
    }

    /** Why the store did nothing. */
    fun store(error: Throwable): String {
        if (error !is StoreException) {
            return error.message ?: error.toString()
        }
        return when (error) {
            is StoreException.NotFound -> w(R.string.store_not_found)
            is StoreException.Host -> host(error.problem)
            is StoreException.Credential -> when (error.problem) {
                CredentialProblem.NAME -> w(R.string.store_credential_name)
                CredentialProblem.NO_KEY -> w(R.string.store_credential_no_key)
            }
            is StoreException.Key -> key(error.problem)
            is StoreException.GroupName -> w(R.string.store_group_name)
            is StoreException.GroupNotFound -> w(R.string.store_group_not_found)
            is StoreException.GroupIntoItself -> w(R.string.store_group_into_itself)
            is StoreException.SnippetName -> w(R.string.store_snippet_name)
            is StoreException.SnippetCommand -> w(R.string.store_snippet_command)
            is StoreException.SnippetCategoryName -> w(R.string.store_snippet_category_name)
            is StoreException.SnippetCategoryNameTaken -> w(R.string.store_snippet_category_name_taken)
            is StoreException.SnippetCategoryNotFound -> w(R.string.store_snippet_category_not_found)
            is StoreException.SnippetCategoryIntoItself -> w(R.string.store_snippet_category_into_itself)
            is StoreException.HistoryFile -> w(R.string.store_history_file)
            is StoreException.CredentialNotFound -> w(R.string.store_credential_not_found)
            is StoreException.JumpHostNotFound -> w(R.string.host_problem_deleted_jump_host)
            is StoreException.JumpThroughItself -> w(R.string.store_jump_through_itself)
            is StoreException.HasDependents -> w(R.string.store_has_dependents)
            is StoreException.NotSsh -> w(R.string.store_not_ssh)
            is StoreException.KeyNotSaved -> w(R.string.store_key_not_saved, error.detail)
            is StoreException.Secret -> secret(error.problem)
            is StoreException.AiProvider -> aiProvider(error.problem)
            is StoreException.Closed -> w(R.string.closed)
            is StoreException.Internal -> error.detail
        }
    }

    /** A field of the host form, as the desktop's form words it. */
    fun host(problem: HostProblem): String = when (problem) {
        HostProblem.ADDRESS -> w(R.string.host_problem_address)
        HostProblem.PORT -> w(R.string.host_problem_port)
        HostProblem.NO_JUMP_HOSTS -> w(R.string.host_problem_no_jump_hosts)
        HostProblem.DELETED_JUMP_HOST -> w(R.string.host_problem_deleted_jump_host)
        HostProblem.PROXY_ADDRESS -> w(R.string.host_problem_proxy_address)
        HostProblem.PROXY_PORT -> w(R.string.host_problem_proxy_port)
        HostProblem.PROXY_COMMAND -> w(R.string.host_problem_proxy_command)
        HostProblem.PROXY_COMMAND_NEEDS_SSH -> w(R.string.host_problem_proxy_command_needs_ssh)
    }

    /** What is wrong with a private key's text. */
    fun key(problem: KeyProblem): String = when (problem) {
        is KeyProblem.Empty -> w(R.string.key_problem_empty)
        is KeyProblem.PublicKey -> w(R.string.key_problem_public_key)
        is KeyProblem.Unreadable -> w(R.string.key_problem_unreadable)
    }

    /** What the store could not keep after a change it made. */
    fun storeFailure(failure: StoreFailure): String = when (failure) {
        is StoreFailure.NotSaved -> notSaved(failure.change, failure.detail)
        is StoreFailure.KeyNotDeleted -> w(R.string.store_failure_key_not_deleted, failure.detail)
        is StoreFailure.Secret ->
            if (failure.writing) {
                w(R.string.store_failure_secret_write, secret(failure.problem))
            } else {
                w(R.string.store_failure_secret_read, secret(failure.problem))
            }
        is StoreFailure.SyncedSecret -> w(R.string.store_failure_synced_secret, secret(failure.problem))
    }

    private fun notSaved(change: ChangeKind, detail: String): String = when (change) {
        ChangeKind.NEW_HOST -> w(R.string.not_saved_new_host, detail)
        ChangeKind.SAVE_HOST -> w(R.string.not_saved_save_host, detail)
        ChangeKind.DELETE_HOST -> w(R.string.not_saved_delete_host, detail)
        ChangeKind.DUPLICATE_HOST -> w(R.string.not_saved_duplicate_host, detail)
        ChangeKind.HOST_ORDER, ChangeKind.MOVE_IN_TREE -> w(R.string.not_saved_host_order, detail)
        ChangeKind.NEW_GROUP -> w(R.string.not_saved_new_group, detail)
        ChangeKind.SAVE_GROUP -> w(R.string.not_saved_save_group, detail)
        ChangeKind.DELETE_GROUP -> w(R.string.not_saved_delete_group, detail)
        ChangeKind.GROUP_EXPANDED -> w(R.string.not_saved_group_expanded, detail)
        ChangeKind.NEW_CREDENTIAL -> w(R.string.not_saved_new_credential, detail)
        ChangeKind.SAVE_CREDENTIAL -> w(R.string.not_saved_save_credential, detail)
        ChangeKind.DELETE_CREDENTIAL -> w(R.string.not_saved_delete_credential, detail)
        ChangeKind.RECENT -> w(R.string.not_saved_recent, detail)
        ChangeKind.NEW_SNIPPET -> w(R.string.not_saved_new_snippet, detail)
        ChangeKind.SAVE_SNIPPET -> w(R.string.not_saved_save_snippet, detail)
        ChangeKind.DELETE_SNIPPET -> w(R.string.not_saved_delete_snippet, detail)
        ChangeKind.NEW_SNIPPET_CATEGORY -> w(R.string.not_saved_new_snippet_category, detail)
        ChangeKind.SAVE_SNIPPET_CATEGORY -> w(R.string.not_saved_save_snippet_category, detail)
        ChangeKind.DELETE_SNIPPET_CATEGORY -> w(R.string.not_saved_delete_snippet_category, detail)
        ChangeKind.OTHER -> w(R.string.not_saved_other, detail)
    }

    fun secret(problem: SecretProblem): String = when (problem) {
        is SecretProblem.Unavailable -> w(R.string.secret_unavailable)
        is SecretProblem.Keychain -> problem.detail
        is SecretProblem.KeyFile -> problem.detail
    }

    /** Why a call on a connection, terminal or session failed. */
    fun ssh(error: Throwable): String {
        if (error !is SshException) {
            return error.message ?: error.toString()
        }
        return when (error) {
            is SshException.NotConnected -> w(R.string.not_connected)
            is SshException.Closed -> w(R.string.closed)
            is SshException.Failed -> failure(error.failure)
            is SshException.Internal -> error.detail
        }
    }

    /** One link in words; [rest] is what lies under it. */
    fun link(link: FailureLink, rest: List<FailureLink> = emptyList()): String = when (link) {
        is FailureLink.Connect -> connect(link.error)
        is FailureLink.KnownHosts -> knownHosts(link.error)
        is FailureLink.Auth -> auth(link.error)
        is FailureLink.Agent -> agent(link.error)
        is FailureLink.Proxy -> proxy(link.error)
        is FailureLink.Route -> route(link.error, rest)
        is FailureLink.MissingCredential -> missing(link.need)
        is FailureLink.PasswordWanted -> w(R.string.link_password_wanted)
        is FailureLink.Channel -> channel(link.error)
        is FailureLink.NoCommonAlgorithm -> noCommon(link.kind, link.theirs.joinToString(w(R.string.list_separator)))
        is FailureLink.TimedOut -> w(R.string.link_timed_out)
        is FailureLink.ConnectionLost -> w(R.string.link_connection_lost)
        is FailureLink.Io -> io(link.kind, link.detail)
        is FailureLink.Sftp -> sftp(link.error, rest)
        is FailureLink.Upload -> upload(link.error, rest)
        is FailureLink.Download -> download(link.error, rest)
        is FailureLink.Journal -> journal(link.error)
        is FailureLink.Edit -> edit(link.error, rest)
        is FailureLink.SftpStatus -> sftpStatus(link.status, link.message)
        is FailureLink.Cancelled -> w(R.string.link_cancelled)
        is FailureLink.Other -> link.detail
    }

    private fun connect(error: ConnectError): String = when (error) {
        is ConnectError.Handshake -> w(R.string.connect_handshake)
        is ConnectError.Unreachable -> w(R.string.connect_unreachable, error.host, error.port.toString())
        is ConnectError.Cancelled -> w(R.string.connect_cancelled)
        is ConnectError.NoJumpHosts -> w(R.string.connect_no_jump_hosts)
        is ConnectError.ViewClosed -> w(R.string.connect_view_closed)
        is ConnectError.PromptCancelled -> w(R.string.connect_prompt_cancelled)
    }

    private fun knownHosts(error: KnownHostsError): String = when (error) {
        is KnownHostsError.ReadFailed -> w(R.string.known_hosts_read_failed, error.path)
        is KnownHostsError.WriteFailed -> w(R.string.known_hosts_write_failed, error.path)
        is KnownHostsError.Corrupt -> w(R.string.known_hosts_corrupt, error.path)
        is KnownHostsError.Unreadable -> w(R.string.known_hosts_unreadable, error.path)
        is KnownHostsError.ChangedWhileSaving -> w(R.string.known_hosts_changed_while_saving)
    }

    private fun auth(error: AuthError): String = when (error) {
        is AuthError.MethodsUnknown -> w(R.string.auth_methods_unknown)
        is AuthError.AgentRejected -> w(R.string.auth_agent_rejected)
        is AuthError.AgentNoPublicKey -> w(R.string.auth_agent_no_public_key)
        is AuthError.RsaHash -> w(R.string.auth_rsa_hash)
        is AuthError.AgentHash -> w(R.string.auth_agent_hash)
        is AuthError.KeyFailed -> w(R.string.auth_key_failed)
        is AuthError.KeyRejected -> w(R.string.auth_key_rejected)
        is AuthError.NoKeyAccepted -> w(R.string.auth_no_key_accepted)
        is AuthError.KeyNotChosen -> w(R.string.auth_key_not_chosen)
        is AuthError.KeyUnreadable -> w(R.string.auth_key_unreadable, error.path)
        is AuthError.KeyTooManyAttempts -> w(R.string.auth_key_too_many_attempts)
        is AuthError.PasswordFailed -> w(R.string.auth_password_failed)
        is AuthError.Cancelled -> w(R.string.auth_cancelled)
        is AuthError.InvalidReply -> w(R.string.auth_invalid_reply)
        is AuthError.KeyboardStartFailed -> w(R.string.auth_keyboard_start_failed)
        is AuthError.KeyboardCancelled -> w(R.string.auth_keyboard_cancelled)
        is AuthError.KeyboardFailed -> w(R.string.auth_keyboard_failed)
        is AuthError.Failed -> w(R.string.auth_failed)
    }

    private fun agent(error: AgentProblem): String = when (error) {
        // A phone has no agent: what the reason says is a computer's.
        is AgentProblem.Unreachable -> w(R.string.agent_unreachable)
        is AgentProblem.Empty -> w(R.string.agent_empty)
        is AgentProblem.Unsigned -> w(R.string.agent_unsigned)
    }

    private fun proxy(error: ProxyError): String = when (error) {
        is ProxyError.BadCredentials -> w(R.string.proxy_bad_credentials)
        is ProxyError.AuthRequired -> w(R.string.proxy_auth_required)
        is ProxyError.Forbidden -> w(R.string.proxy_forbidden, error.target)
        is ProxyError.ReplyTooLong -> w(R.string.proxy_reply_too_long)
        is ProxyError.Closed -> w(R.string.proxy_closed)
        is ProxyError.HttpBadGateway -> w(R.string.proxy_http_bad_gateway, error.target)
        is ProxyError.HttpGatewayTimeout -> w(R.string.proxy_http_gateway_timeout, error.target)
        is ProxyError.HttpRefused -> w(R.string.proxy_http_refused, error.status)
        is ProxyError.HttpUnrecognized -> w(R.string.proxy_http_unrecognized)
        is ProxyError.SocksUnrecognized -> w(R.string.proxy_socks_unrecognized)
        is ProxyError.SocksCredentialsTooLong -> w(R.string.proxy_socks_credentials_too_long)
        is ProxyError.SocksNoPasswordAuth -> w(R.string.proxy_socks_no_password_auth)
        is ProxyError.SocksHostTooLong -> w(R.string.proxy_socks_host_too_long)
        is ProxyError.SocksRulesForbid -> w(R.string.proxy_socks_rules_forbid, error.target)
        is ProxyError.SocksNetworkUnreachable -> w(R.string.proxy_socks_network_unreachable, error.target)
        is ProxyError.SocksHostUnreachable -> w(R.string.proxy_socks_host_unreachable, error.target)
        is ProxyError.SocksRefused -> w(R.string.proxy_socks_refused, error.target)
        is ProxyError.SocksTimeout -> w(R.string.proxy_socks_timeout, error.target)
        is ProxyError.SocksInternal -> w(R.string.proxy_socks_internal, error.target)
        is ProxyError.SocksNoConnect -> w(R.string.proxy_socks_no_connect)
        is ProxyError.SocksAddressType -> w(R.string.proxy_socks_address_type)
    }

    /** Where on the way the connection failed; what went wrong there is the next link. */
    private fun route(failure: RouteFailure, rest: List<FailureLink>): String = when (failure) {
        is RouteFailure.JumpDeleted -> w(R.string.route_jump_deleted, failure.number.toString())
        is RouteFailure.Jump -> w(R.string.route_jump, failure.name)
        is RouteFailure.JumpForward -> {
            val target = "${failure.host}:${failure.port}"
            when (failure.problem) {
                ForwardProblem.CONNECT_FAILED -> w(R.string.route_forward_connect_failed, failure.name, target)
                ForwardProblem.PROHIBITED -> w(R.string.route_forward_prohibited, failure.name, target)
                ForwardProblem.TIMED_OUT -> w(R.string.route_forward_timed_out, failure.name, target)
                ForwardProblem.CHANNEL_FAILED -> w(R.string.route_forward_channel_failed, failure.name, target)
            }
        }
        is RouteFailure.ProxyUnreachable -> w(R.string.route_proxy_unreachable, failure.host, failure.port.toString())
        is RouteFailure.Proxy -> w(R.string.route_proxy)
        // What the command said is the reason; what the login made of its going away is not.
        is RouteFailure.ProxyCommand -> w(R.string.route_proxy_command_start_failed, chain(rest))
        is RouteFailure.ProxyCommandExited -> {
            val code = failure.code
            when {
                code != null && failure.output.isNotEmpty() ->
                    w(R.string.route_proxy_command_exited, code.toString(), failure.output)
                code != null -> w(R.string.route_proxy_command_exited_silently, code.toString())
                failure.output.isNotEmpty() -> w(R.string.route_proxy_command_ended, failure.output)
                else -> w(R.string.route_proxy_command_ended_silently)
            }
        }
        is RouteFailure.ProxyCommandUnsafe -> w(R.string.route_proxy_command_unsafe, "%" + failure.token)
        is RouteFailure.ProxyCommandUnsupported -> w(R.string.route_proxy_command_unsupported)
    }

    private fun missing(need: MissingCredential): String = when (need) {
        is MissingCredential.Password ->
            if (need.rejected) w(R.string.missing_password_rejected) else w(R.string.missing_password)
        is MissingCredential.Passphrase ->
            if (need.rejected) w(R.string.missing_passphrase_rejected) else w(R.string.missing_passphrase)
        is MissingCredential.KeyboardInteractive -> w(R.string.missing_keyboard_interactive)
    }

    private fun channel(error: ChannelError): String = when (error) {
        ChannelError.SESSION_FAILED -> w(R.string.channel_session_failed)
        ChannelError.PTY_REFUSED -> w(R.string.channel_pty_refused)
        ChannelError.SHELL_REFUSED -> w(R.string.channel_shell_refused)
        ChannelError.WRITE_FAILED -> w(R.string.channel_write_failed)
        ChannelError.RESIZE_FAILED -> w(R.string.channel_resize_failed)
        ChannelError.EXEC_CHANNEL_FAILED -> w(R.string.channel_exec_channel_failed)
        ChannelError.EXEC_SEND_FAILED -> w(R.string.channel_exec_send_failed)
        ChannelError.EXEC_REFUSED -> w(R.string.channel_exec_refused)
        ChannelError.EXEC_TIMEOUT -> w(R.string.channel_exec_timeout)
        ChannelError.EXEC_LOST -> w(R.string.channel_exec_lost)
        ChannelError.SFTP_REFUSED -> w(R.string.channel_sftp_refused)
        ChannelError.SFTP_TIMEOUT -> w(R.string.channel_sftp_timeout)
        ChannelError.SHELL_ONLY -> w(R.string.channel_shell_only)
        ChannelError.SHELL_ONLY_SFTP -> w(R.string.channel_shell_only_sftp)
    }

    private fun noCommon(kind: AlgorithmKind, theirs: String): String = when (kind) {
        AlgorithmKind.KEY_EXCHANGE -> w(R.string.no_common_key_exchange, theirs)
        AlgorithmKind.HOST_KEY -> w(R.string.no_common_host_key, theirs)
        AlgorithmKind.CIPHER -> w(R.string.no_common_cipher, theirs)
        AlgorithmKind.MAC -> w(R.string.no_common_mac, theirs)
        AlgorithmKind.COMPRESSION -> w(R.string.no_common_compression, theirs)
    }

    /** The system's error: its common kinds in words, the rest as the system says. */
    private fun io(kind: IoKind, detail: String): String = when (kind) {
        IoKind.CONNECTION_REFUSED -> w(R.string.io_connection_refused)
        IoKind.CONNECTION_RESET -> w(R.string.io_connection_reset)
        IoKind.CONNECTION_ABORTED -> w(R.string.io_connection_aborted)
        IoKind.NOT_CONNECTED -> w(R.string.not_connected)
        IoKind.TIMED_OUT -> w(R.string.link_timed_out)
        IoKind.HOST_UNREACHABLE -> w(R.string.io_host_unreachable)
        IoKind.NETWORK_UNREACHABLE -> w(R.string.io_network_unreachable)
        IoKind.NOT_FOUND -> w(R.string.io_not_found)
        IoKind.PERMISSION_DENIED -> w(R.string.io_permission_denied)
        IoKind.ALREADY_EXISTS -> w(R.string.io_already_exists)
        IoKind.STORAGE_FULL -> w(R.string.io_storage_full)
        IoKind.CLOSED -> w(R.string.io_closed)
        IoKind.OTHER -> detail
    }

    internal fun w(id: Int, vararg args: Any): String = Words.get(id, *args)
}
