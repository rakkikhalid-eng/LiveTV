package com.example.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec

@OptIn(ExperimentalFoundationApi::class)
object EdgeOnlyBringIntoViewSpec : BringIntoViewSpec {
  @Suppress("OVERRIDE_DEPRECATION")
  override val scrollAnimationSpec: AnimationSpec<Float> = snap()

  override fun calculateScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
  ): Float {
    val edgeMargin = 8f
    val trailingEdge = offset + size
    return when {
      // Keep the list completely still while the newly focused row is comfortably inside the viewport.
      offset >= edgeMargin && trailingEdge <= containerSize - edgeMargin -> 0f
      // Item taller than viewport and spans both edges -> do not scroll.
      size > containerSize && offset < 0f && trailingEdge > containerSize -> 0f
      // Focused item clipped above top edge -> bring immediately inside with small margin.
      offset < edgeMargin -> offset - edgeMargin
      // Focused item reached/crossed bottom edge -> bring bottom edge inside with small margin.
      else -> trailingEdge - (containerSize - edgeMargin)
    }
  }
}
