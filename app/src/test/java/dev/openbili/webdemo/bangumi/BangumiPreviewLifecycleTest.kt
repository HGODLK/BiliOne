package dev.openbili.webdemo.bangumi

import android.app.Application
import androidx.media3.common.MediaItem
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class BangumiPreviewLifecycleTest {
  @Test
  fun gestureKeepsMediaButLeavingPageClearsIt() {
    val viewModel = BangumiPreviewPlayerViewModel(RuntimeEnvironment.getApplication())
    val player = viewModel.preparePlayer()
    try {
      player.setMediaItem(MediaItem.fromUri("https://media/preview.mp4"))
      viewModel.pauseForGesture()
      assertEquals(1, player.mediaItemCount)
      viewModel.pauseForInactivePage()
      assertEquals(0, player.mediaItemCount)
      assertEquals(BangumiPreviewPlayerState.Idle, viewModel.state.value)
      viewModel.pauseForInactivePage()
      assertEquals(0, player.mediaItemCount)
    } finally {
      player.release()
    }
  }
}
