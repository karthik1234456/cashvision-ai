package com.cashvision.app.ml

import org.junit.Assert.assertEquals
import org.junit.Test

class GuideBoxCropTest {

  @Test
  fun landscapeFrameCropsCenteredSquareMatchingGuideBox() {
    val crop = GuideBoxCrop.computeSquareCrop(width = 1280, height = 720)
    assertEquals(518, crop.size)
    assertEquals((1280 - 518) / 2, crop.left)
    assertEquals((720 - 518) / 2, crop.top)
  }

  @Test
  fun portraitFrameCropsCenteredSquareMatchingGuideBox() {
    val crop = GuideBoxCrop.computeSquareCrop(width = 720, height = 1280)
    assertEquals(518, crop.size)
    assertEquals((720 - 518) / 2, crop.left)
    assertEquals((1280 - 518) / 2, crop.top)
  }

  @Test
  fun squareFrameWithFullFractionKeepsFullSquare() {
    val crop = GuideBoxCrop.computeSquareCrop(width = 400, height = 400, boxFraction = 1.0f)
    assertEquals(SquareCropRect(left = 0, top = 0, size = 400), crop)
  }

  @Test
  fun tightGuideBoxCropsSmallerCenterSquareForClutter() {
    val crop = GuideBoxCrop.computeSquareCrop(
      width = 1000,
      height = 1000,
      boxFraction = GuideBoxCrop.TIGHT_GUIDE_BOX_FRACTION,
    )
    assertEquals(580, crop.size)
    assertEquals(210, crop.left)
    assertEquals(210, crop.top)
  }
}
