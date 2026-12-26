package com.biliss.core.motion

// 参考 MusicOne PlaylistReturnPolicy.kt 3–9 行。普通歌单参数保留默认值。

/** 关联详情收回来源菜单；普通歌单继续让封面按原行程自由拖动。 */
internal fun playlistPullTravel(gestureHeight: Float, hostHeight: Float = 0f, entityPage: Boolean = false): Float =
    (if (entityPage && hostHeight > 0f) hostHeight else gestureHeight).coerceAtLeast(1f) * .65f

/** 双栏左侧信息区独立关闭，右侧歌曲和专辑列表保留滚动。 */
fun artistPullRegionAllowed(wide: Boolean, x: Float, width: Int): Boolean =
    !wide || x < width * .43f
