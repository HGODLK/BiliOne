package com.biliss.app

import android.content.pm.ActivityInfo
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 播放页里的动作：进出全屏时画面边放大边转过去；发弹幕的输入框就地展开。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class FullscreenRenderTest : RenderTest() {
  private fun turn(tag: String) = shoot("$tag-back", false, {
    compose.onNodeWithContentDescription("全屏").assertDoesNotExist()
    tapPlayer()
    compose.onNodeWithContentDescription("全屏").performClick()
    repeat(8) { step(48); save("$tag-open$it") }
    settle()
    assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, compose.activity.requestedOrientation)
    save("$tag-shown")
    if (tag != "fly-turnwide") {
      compose.onNodeWithContentDescription("退出全屏").assertDoesNotExist()
      tapPlayer()
    }
    compose.onAllNodesWithContentDescription("退出全屏").onFirst().performClick()
    repeat(8) { step(48); save("$tag-close$it") }
    settle()
    val expected = if (tag == "fly-turnphone") ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    assertEquals(expected, compose.activity.requestedOrientation)
    if (tag != "fly-turnwide") {
      compose.onNodeWithContentDescription("全屏").assertDoesNotExist()
      tapPlayer()
    }
    compose.onNodeWithContentDescription("全屏").assertExists()
  }) { Root(video) }

  @Test @Config(qualifiers = Phone) fun phone() = turn("fly-turnphone")
  @Test @Config(qualifiers = Upright) fun tablet() = turn("fly-turntablet")
  @Test @Config(qualifiers = Tablet) fun wide() = turn("fly-turnwide")

  /** 网络是假的，一定发不出去：文字要滑回来，不能丢。 */
  @Test @Config(qualifiers = Phone) fun composer() = shoot("composer-kept", false, {
    signIn()
    tapPlayer()
    compose.onNodeWithText("发弹幕").performClick()
    repeat(4) { step(48); save("composer-open$it") }
    settle()
    compose.onNode(hasSetTextAction()).performTextInput("前方高能")
    settle()
    save("composer-shown")
    compose.onNodeWithContentDescription("发送弹幕").performClick()
    repeat(3) { step(48); save("composer-send$it") }
    settle()
    compose.onNodeWithText("前方高能").assertExists()
  }) { Root(video) }

  @Test @Config(qualifiers = Tablet) fun wideComposer() = shoot("composer-wide", false, {
    signIn()
    tapPlayer()
    compose.onNodeWithText("发弹幕").performClick()
    settle()
    compose.onNode(hasSetTextAction()).assertExists()
  }) { Root(video) }
}
