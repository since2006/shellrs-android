package com.shellrs.android.hosts

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shellrs.android.R
import com.shellrs.core.Host
import com.shellrs.core.HostOs

/**
 * The host's colored mark: its system's logo on the brand's color once the system is known, else
 * its initial on the color its address picks. Always in color; gray is for offline. [os] is for a
 * [host] kept from before its system was known.
 */
@Composable
fun HostMark(host: Host, modifier: Modifier = Modifier, os: HostOs? = host.os, dimmed: Boolean = false, size: Dp = 36.dp) {
    val background = if (dimmed) Color.Gray else rgb(os?.brandColor ?: host.markColor)
    val foreground = if (!dimmed && os?.brandColor != null) os.brandForeground?.let(::rgb) ?: Color.White else Color.White
    val logo = os?.let { OsLogos.byKey[it.key] }
    Box(
        modifier = modifier
            .size(size)
            .background(background, RoundedCornerShape(size * 2 / 9)),
        contentAlignment = Alignment.Center,
    ) {
        if (logo != null) {
            Image(
                painterResource(logo),
                contentDescription = null,
                colorFilter = ColorFilter.tint(foreground),
                modifier = Modifier.size(size * 5 / 9),
            )
        } else {
            Text(
                host.title.firstOrNull()?.uppercase() ?: "?",
                color = foreground,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 17 / 36).sp,
            )
        }
    }
}

/** A color as the core gives it: 0xRRGGBB. */
fun rgb(value: UInt): Color = Color(0xFF000000.toInt() or (value and 0xFFFFFFu).toInt())

/**
 * The systems' logos, by the key the desktop names its icons with: the desktop's Simple Icons (CC0),
 * in the order the core lists the systems.
 */
object OsLogos {
    val byKey: Map<String, Int> = mapOf(
        "ubuntu" to R.drawable.os_ubuntu,
        "debian" to R.drawable.os_debian,
        "fedora" to R.drawable.os_fedora,
        "rhel" to R.drawable.os_rhel,
        "centos" to R.drawable.os_centos,
        "rocky" to R.drawable.os_rocky,
        "almalinux" to R.drawable.os_almalinux,
        "arch" to R.drawable.os_arch,
        "alpine" to R.drawable.os_alpine,
        "suse" to R.drawable.os_suse,
        "gentoo" to R.drawable.os_gentoo,
        "kali" to R.drawable.os_kali,
        "manjaro" to R.drawable.os_manjaro,
        "raspbian" to R.drawable.os_raspbian,
        "linux" to R.drawable.os_linux,
        "macos" to R.drawable.os_macos,
        "windows" to R.drawable.os_windows,
        "freebsd" to R.drawable.os_freebsd,
        "openbsd" to R.drawable.os_openbsd,
        "netbsd" to R.drawable.os_netbsd,
    )
}
