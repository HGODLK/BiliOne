package com.biliss.core.design

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState

/** 滚过了多少像素；第一项都滚没了就算很远。跟着列表一起走的标题据此移动。 */
fun LazyGridState.scrolled(): Float = if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.toFloat() else Far

fun LazyStaggeredGridState.scrolled(): Float = if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.toFloat() else Far

fun LazyListState.scrolled(): Float = if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset.toFloat() else Far

private const val Far = 2_000f
