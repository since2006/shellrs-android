package com.shellrs.android.update

import androidx.core.content.FileProvider

/**
 * The updates downloaded, as content the system's installer may read: where an update is opened in
 * it rather than installed in a session (Xiaomi's phones). A class of its own, beside the app's
 * provider of its downloads, as a manifest takes one provider per class.
 */
class UpdateFileProvider : FileProvider()
