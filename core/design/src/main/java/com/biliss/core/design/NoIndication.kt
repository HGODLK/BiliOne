package com.biliss.core.design

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DelegatableNode

/** 全局去掉水波纹；按压反馈由各控件自己的缩放完成。 */
internal object NoIndication : IndicationNodeFactory {
  override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}

  override fun equals(other: Any?) = other === this

  override fun hashCode() = -1
}
