package com.biliss.core.motion

import androidx.compose.animation.core.AnimationSpec

/** 卡片长成页面。中途反向时 [motionTween] 自己会带着原来的速度走。每次打开现取，改了手感马上生效。 */
val PageEnterAnimation: AnimationSpec<Float> get() = motionTween(Pace.PAGE)
val PageReturnAnimation: AnimationSpec<Float> get() = motionTween(Pace.PAGE_BACK)
val PageGestureSettlement: AnimationSpec<Float> get() = motionSpring(Pull.PART)

/** 播放页、设置、全屏走满整屏，展开舒展一些。 */
val StageEnterAnimation: AnimationSpec<Float> get() = motionTween(Pace.STAGE)
val StageReturnAnimation: AnimationSpec<Float> get() = motionTween(Pace.STAGE_BACK)
val StageGestureSettlement: AnimationSpec<Float> get() = motionSpring(Pull.STAGE)
