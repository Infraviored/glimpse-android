package com.infraviored.glimpse.data

import java.net.URLEncoder

/** Addresses of Nextcloud's own pages for what Glimpse shows. */
object Links {
    fun file(server: String, fileId: Long): String = "$server/index.php/f/$fileId"

    fun folder(server: String, path: String): String =
        "$server/index.php/apps/files/files?dir=" +
            URLEncoder.encode(Paths.normalize(path), "UTF-8").replace("+", "%20").replace("%2F", "/")

    fun trash(server: String): String = "$server/index.php/apps/files/trashbin"
}
