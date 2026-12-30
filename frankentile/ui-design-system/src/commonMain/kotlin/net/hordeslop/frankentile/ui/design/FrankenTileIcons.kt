// SPDX-License-Identifier: Apache-2.0 OR Unlicense

package net.hordeslop.frankentile.ui.design

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Semantic vector icon slots backed by Material Icons Extended so each visual
 * style can supply consistent iconography across Android, iOS, Desktop, and Wasm.
 */
data class FrankenTileIconSet(
    val editor: ImageVector,
    val history: ImageVector,
    val settings: ImageVector,
    val apiKey: ImageVector,
    val menu: ImageVector,
    val layout: ImageVector,
    val pickImage: ImageVector,
    val sample: ImageVector,
    val rename: ImageVector,
    val copy: ImageVector,
    val share: ImageVector,
    val openExternal: ImageVector,
    val export: ImageVector,
    val play: ImageVector,
    val pause: ImageVector,
    val stop: ImageVector,
    val refresh: ImageVector,
    val delete: ImageVector,
    val duplicate: ImageVector,
    val close: ImageVector,
    val search: ImageVector,
    val folder: ImageVector,
    val check: ImageVector,
    val expandMore: ImageVector,
    val expandLess: ImageVector,
    val add: ImageVector,
    val remove: ImageVector,
    val zoomReset: ImageVector,
    val visibility: ImageVector,
    val visibilityOff: ImageVector,
    val warning: ImageVector,
    val error: ImageVector,
    val info: ImageVector,
)

val DefaultFrankenTileIcons: FrankenTileIconSet = FrankenTileIconSet(
    editor = Icons.Outlined.Edit,
    history = Icons.Outlined.History,
    settings = Icons.Outlined.Settings,
    apiKey = Icons.Outlined.Key,
    menu = Icons.Outlined.Menu,
    layout = Icons.Outlined.Dashboard,
    pickImage = Icons.Outlined.Image,
    sample = Icons.Outlined.AutoAwesome,
    rename = Icons.Outlined.DriveFileRenameOutline,
    copy = Icons.Outlined.ContentCopy,
    share = Icons.Outlined.Share,
    openExternal = Icons.Outlined.OpenInNew,
    export = Icons.Outlined.Download,
    play = Icons.Outlined.PlayArrow,
    pause = Icons.Outlined.Pause,
    stop = Icons.Outlined.Stop,
    refresh = Icons.Outlined.Refresh,
    delete = Icons.Outlined.Delete,
    duplicate = Icons.Outlined.ContentCopy,
    close = Icons.Outlined.Close,
    search = Icons.Outlined.Search,
    folder = Icons.Outlined.Folder,
    check = Icons.Outlined.Check,
    expandMore = Icons.Outlined.ExpandMore,
    expandLess = Icons.Outlined.ExpandLess,
    add = Icons.Outlined.Add,
    remove = Icons.Outlined.Remove,
    zoomReset = Icons.Outlined.RestartAlt,
    visibility = Icons.Outlined.Visibility,
    visibilityOff = Icons.Outlined.VisibilityOff,
    warning = Icons.Outlined.WarningAmber,
    error = Icons.Outlined.ErrorOutline,
    info = Icons.Outlined.Info,
)
