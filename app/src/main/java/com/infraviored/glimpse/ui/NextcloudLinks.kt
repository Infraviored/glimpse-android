package com.infraviored.glimpse.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.infraviored.glimpse.R

private const val FILES_APP = "com.nextcloud.client"

/**
 * One of Nextcloud's own pages. The Nextcloud Files app takes file links (its manifest
 * accepts ".../f/<id>", not folders or the trash bin): with [file] it is asked first, else and
 * without it the browser.
 */
fun Context.openNextcloud(url: String, file: Boolean = false) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (file) {
        try {
            startActivity(Intent(intent).setPackage(FILES_APP))
            return
        } catch (e: ActivityNotFoundException) {
            // Not installed: the browser
        }
    }
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, getString(R.string.error_no_browser_link), Toast.LENGTH_SHORT).show()
    }
}
