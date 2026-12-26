package com.shellrs.android.describe

import com.shellrs.android.R
import com.shellrs.core.DownloadError
import com.shellrs.core.EditError
import com.shellrs.core.FailureLink
import com.shellrs.core.JournalError
import com.shellrs.core.RouteFailure
import com.shellrs.core.SftpDisconnect
import com.shellrs.core.SftpError
import com.shellrs.core.SftpStatus
import com.shellrs.core.UploadError

// The SFTP engine's failures, questions and notes, worded as the desktop words them (its
// locales/sftp.yml).

/**
 * Whether [link] puts what lies under it in a sentence of its own, such as 「无法上传：…」, which
 * ends the chain there.
 */
fun Describe.saysTheRest(link: FailureLink): Boolean = when (link) {
    is FailureLink.Sftp -> link.error is SftpError.ListFailed || link.error is SftpError.DeleteFailed
    is FailureLink.Upload -> link.error is UploadError.Failed
    is FailureLink.Download -> link.error is DownloadError.Failed
    is FailureLink.Edit -> link.error == EditError.INTERRUPTED
    // A proxy command's own words, or its start's reason, say why.
    is FailureLink.Route -> link.error.let {
        it is RouteFailure.ProxyCommand || it is RouteFailure.ProxyCommandExited ||
            it is RouteFailure.ProxyCommandUnsafe || it is RouteFailure.ProxyCommandUnsupported
    }
    else -> false
}

/** Why an SFTP session has no channel now. */
fun Describe.disconnect(reason: SftpDisconnect): String = when (reason) {
    is SftpDisconnect.ByUser -> w(R.string.disconnect_by_user)
    is SftpDisconnect.Dropped -> w(R.string.disconnect_dropped)
    is SftpDisconnect.DroppedKept -> w(R.string.disconnect_dropped_kept)
    is SftpDisconnect.LoginFailed -> failure(reason.failure)
    is SftpDisconnect.Failed -> firstLink(reason.failure)
}

fun Describe.sftp(error: SftpError, rest: List<FailureLink>): String = when (error) {
    is SftpError.StartTimeout -> w(R.string.sftp_start_timeout)
    is SftpError.NoV3 -> w(R.string.sftp_no_v3)
    is SftpError.NoPath -> w(R.string.sftp_no_path)
    is SftpError.NoLinkTarget -> w(R.string.sftp_no_link_target)
    is SftpError.AmbiguousName -> w(R.string.sftp_ambiguous_name)
    is SftpError.NameNotInCharset -> w(R.string.sftp_name_not_in_charset, error.name)
    is SftpError.RemotePathInvalid -> w(R.string.sftp_remote_path_invalid)
    is SftpError.FileNameInvalid -> w(R.string.sftp_file_name_invalid, error.name)
    is SftpError.NothingToUpload -> w(R.string.sftp_nothing_to_upload)
    is SftpError.NothingToDownload -> w(R.string.sftp_nothing_to_download)
    is SftpError.DownloadTargetRelative -> w(R.string.sftp_download_target_relative)
    is SftpError.FileNameNotUtf8 -> w(R.string.sftp_file_name_not_utf8)
    is SftpError.Exists -> w(R.string.sftp_exists, error.name)
    is SftpError.HostKeyChanged -> w(R.string.sftp_host_key_changed)
    is SftpError.NotConnected -> w(R.string.sftp_not_connected)
    is SftpError.NoConnection -> w(R.string.sftp_no_connection)
    is SftpError.ListFailed -> w(R.string.sftp_list_failed, chain(rest))
    is SftpError.DeleteFailed -> w(R.string.sftp_delete_failed, chain(rest))
    is SftpError.Busy -> w(R.string.sftp_busy)
    is SftpError.LocalFolderMissing -> w(R.string.sftp_local_folder_missing, error.path)
    is SftpError.RemoteFolderMissing -> w(R.string.sftp_remote_folder_missing, error.path)
    is SftpError.NotAFolder -> w(R.string.sftp_not_a_folder, error.path)
    is SftpError.SyncToRoot -> w(R.string.sftp_sync_to_root)
    is SftpError.SourceChangedKept -> w(R.string.sftp_source_changed_kept)
    is SftpError.ReconnectIn -> w(R.string.sftp_reconnect_in, error.seconds.toLong(), error.attempt.toLong())
}

fun Describe.upload(error: UploadError, rest: List<FailureLink>): String = when (error) {
    is UploadError.SourceNameNotUtf8 -> w(R.string.upload_source_name_not_utf8)
    is UploadError.TargetBusy -> w(R.string.upload_target_busy)
    is UploadError.ParentMissing -> w(R.string.upload_parent_missing)
    is UploadError.Failed -> w(R.string.upload_failed, chain(rest))
    is UploadError.FolderInTheWay -> w(R.string.upload_folder_in_the_way)
    is UploadError.Exists -> w(R.string.upload_exists, existing(error.size, error.modified))
    is UploadError.ExistsChanged -> w(R.string.upload_exists_changed, existing(error.size, error.modified))
    is UploadError.TargetGone -> w(R.string.upload_target_gone)
    is UploadError.SourceNowFolder -> w(R.string.upload_source_now_folder)
    is UploadError.TargetNotFolder -> w(R.string.upload_target_not_folder)
    is UploadError.SpecialFile -> w(R.string.upload_special_file)
    is UploadError.ResumeFound -> w(R.string.upload_resume_found)
    is UploadError.LinkTargetNotUtf8 -> w(R.string.upload_link_target_not_utf8)
    is UploadError.RecordWithoutLink -> w(R.string.upload_record_without_link)
    is UploadError.TemporaryLinkChanged -> w(R.string.upload_temporary_link_changed)
    is UploadError.RecordWithoutSource -> w(R.string.upload_record_without_source)
    is UploadError.TemporaryKindChanged -> w(R.string.upload_temporary_kind_changed)
    is UploadError.PartialTooLarge -> w(R.string.upload_partial_too_large)
    is UploadError.PipelineEnded -> w(R.string.upload_pipeline_ended)
    is UploadError.PublishUnconfirmed -> w(R.string.upload_publish_unconfirmed)
    is UploadError.TemporaryChanged -> w(R.string.upload_temporary_changed)
    is UploadError.TargetCreated -> w(R.string.upload_target_created)
    is UploadError.BackupChanged -> w(R.string.upload_backup_changed)
    is UploadError.BackupChangedAfterPublish -> w(R.string.upload_backup_changed_after_publish)
    is UploadError.BackupAndTarget -> w(R.string.upload_backup_and_target)
}

fun Describe.download(error: DownloadError, rest: List<FailureLink>): String = when (error) {
    is DownloadError.NameInvalid -> w(R.string.download_name_invalid, error.name)
    is DownloadError.SourceMissing -> w(R.string.download_source_missing)
    is DownloadError.TargetBusy -> w(R.string.download_target_busy)
    is DownloadError.ParentMissing -> w(R.string.download_parent_missing)
    is DownloadError.Failed -> w(R.string.download_failed, chain(rest))
    is DownloadError.TargetInvalid -> w(R.string.download_target_invalid)
    is DownloadError.FolderInTheWay -> w(R.string.download_folder_in_the_way)
    is DownloadError.Exists -> w(R.string.download_exists, existing(error.size, error.modified))
    is DownloadError.ExistsChanged -> w(R.string.download_exists_changed, existing(error.size, error.modified))
    is DownloadError.FileInTheWay -> w(R.string.download_file_in_the_way)
    is DownloadError.SpecialFile -> w(R.string.download_special_file)
    is DownloadError.PartialNotFile -> w(R.string.download_partial_not_file, error.path)
    is DownloadError.PartialTooLarge -> w(R.string.download_partial_too_large)
    is DownloadError.SourceChanged -> w(R.string.download_source_changed)
    is DownloadError.ResumeFound -> w(R.string.download_resume_found)
    is DownloadError.PipelineEnded -> w(R.string.download_pipeline_ended)
    is DownloadError.SourceShrank -> w(R.string.download_source_shrank)
    is DownloadError.LinksUnsupported -> w(R.string.download_links_unsupported)
}

fun Describe.journal(error: JournalError): String = when (error) {
    JournalError.SOURCE_NOT_FILE -> w(R.string.journal_source_not_file)
    JournalError.MISMATCH -> w(R.string.journal_mismatch)
    JournalError.TEMPORARY_INVALID -> w(R.string.journal_temporary_invalid)
    JournalError.REPLACES_FOLDER -> w(R.string.journal_replaces_folder)
    JournalError.UPLOAD_DAMAGED -> w(R.string.journal_upload_damaged)
    JournalError.DOWNLOAD_DAMAGED -> w(R.string.journal_download_damaged)
    JournalError.UNREADABLE -> w(R.string.journal_unreadable)
    JournalError.UNSAVED -> w(R.string.journal_unsaved)
}

fun Describe.edit(error: EditError, rest: List<FailureLink>): String = when (error) {
    EditError.MISSING -> w(R.string.edit_missing)
    EditError.SHRANK -> w(R.string.edit_shrank)
    EditError.GONE_AFTER_SAVE -> w(R.string.edit_gone_after_save)
    // Said by what cut the write short.
    EditError.INTERRUPTED -> chain(rest)
}

/**
 * What the server answered a request with. A plain failure is the server's own words, when it
 * has any beyond the status's name.
 */
fun Describe.sftpStatus(status: SftpStatus, message: String): String = when (status) {
    SftpStatus.EOF -> w(R.string.sftp_status_eof)
    SftpStatus.NO_SUCH_FILE -> w(R.string.sftp_status_no_such_file)
    SftpStatus.PERMISSION_DENIED -> w(R.string.io_permission_denied)
    SftpStatus.FAILURE -> if (message.isEmpty() || message == "Failure") w(R.string.sftp_status_failure) else message
    SftpStatus.BAD_MESSAGE -> w(R.string.sftp_status_bad_message)
    SftpStatus.NO_CONNECTION -> w(R.string.sftp_no_connection)
    SftpStatus.CONNECTION_LOST -> w(R.string.sftp_status_connection_lost)
    SftpStatus.OP_UNSUPPORTED -> w(R.string.sftp_status_op_unsupported)
}

/** What is in the way: its size, and when it was changed if known. */
private fun Describe.existing(size: ULong, modified: ULong?): String {
    val text = Format.size(size)
    modified ?: return text
    return w(R.string.existing_with_time, text, Format.date(modified.toLong()))
}
