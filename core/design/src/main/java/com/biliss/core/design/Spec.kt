package com.biliss.core.design

import androidx.compose.ui.unit.dp

/**
 * 全应用的规格，一处定、处处用。页面里不直接写圆角、控件大小和颜色；
 * 需要新的一档时先加在这里，写明用在哪。
 */
object Corner {
  /** 角标、小标签。 */
  val Tag = 6.dp
  /** 列表行里的小封面。 */
  val Thumb = 12.dp
  /** 视频卡、列表行。 */
  val Card = 16.dp
  val PhoneVideo = 8.dp
  /** 首页大卡、收藏夹卡、底栏。 */
  val Feature = 22.dp
  /** 展开成多行的输入框；收起时正好是胶囊。 */
  val Field = 24.dp
  /** 从底下拉出来的抽屉。 */
  val Drawer = 24.dp
  /** 菜单、面板、侧栏这类整块玻璃。 */
  val Panel = 28.dp
}

object Elevation {
  /** 播放器浮在正文上方的轻阴影。 */
  val Player = 2.dp
}

object Gap {
  val XS = 4.dp
  val S = 8.dp
  val M = 12.dp
  val L = 16.dp
  val XL = 24.dp
  val XXL = 36.dp
}

object IconSize {
  /** 和小字排在一起。 */
  val Inline = 14.dp
  val Small = 18.dp
  /** 按钮和菜单里。 */
  val Normal = 22.dp
  val Large = 28.dp
}

object AvatarSize {
  /** 视频卡下面那一行。 */
  val Tiny = 20.dp
  /** 大卡信息区。 */
  val Card = 30.dp
  /** 评论、列表行。 */
  val Row = 40.dp
  /** 用户列表。 */
  val User = 52.dp
  /** 个人空间。 */
  val Profile = 96.dp
}

object ControlSize {
  /** 圆按钮、标签条、输入框。 */
  val Normal = 48.dp
  /** 卡片和行里的小按钮。 */
  val Small = 36.dp
}

/** 评论编辑区和工具栏的总高度，不含输入法和表情键盘。 */
val CommentPanelLimit = 196.dp
