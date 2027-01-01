/*
 * Copyright 2024 ZXing authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.zxing.client.j2se;

import com.google.zxing.LuminanceSource;
import org.junit.Assert;
import org.junit.Test;

import java.awt.image.BufferedImage;

/**
 * Tests {@link BufferedImageLuminanceSource}.
 */
public final class BufferedImageLuminanceSourceTest extends Assert {

  @Test
  public void testInvalidCropRectangleOnGrayImage() {
    // Create a small TYPE_BYTE_GRAY image (10x10)
    BufferedImage grayImage = new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_GRAY);
    
    // Request a crop rectangle that exceeds the image dimensions
    // left + width = 5 + 10 = 15 > 10 (image width)
    // top + height = 5 + 10 = 15 > 10 (image height)
    Assert.assertThrows(IllegalArgumentException.class, () ->
        new BufferedImageLuminanceSource(grayImage, 5, 5, 10, 10)
    );
  }

  @Test
  public void testInvalidCropRectangleOnColorImage() {
    // Create a small TYPE_INT_ARGB image (10x10)
    BufferedImage colorImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
    
    // Same invalid crop rectangle
    Assert.assertThrows(IllegalArgumentException.class, () ->
        new BufferedImageLuminanceSource(colorImage, 5, 5, 10, 10)
    );
  }

  @Test
  public void testNegativeOffsetOnGrayImage() {
    BufferedImage grayImage = new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_GRAY);
    Assert.assertThrows(IllegalArgumentException.class, () ->
        new BufferedImageLuminanceSource(grayImage, -1, 0, 5, 5)
    );
    Assert.assertThrows(IllegalArgumentException.class, () ->
        new BufferedImageLuminanceSource(grayImage, 0, -1, 5, 5)
    );
  }

  @Test
  public void testNegativeOffsetOnColorImage() {
    BufferedImage colorImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
    Assert.assertThrows(IllegalArgumentException.class, () ->
        new BufferedImageLuminanceSource(colorImage, -1, 0, 5, 5)
    );
  }

  @Test
  public void testCropOffsetOverflowOnGrayImage() {
    BufferedImage grayImage = new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_GRAY);
    // left + width overflows int and wraps negative, so an upper-bound-only check passes
    Assert.assertThrows(IllegalArgumentException.class, () ->
        new BufferedImageLuminanceSource(grayImage, Integer.MAX_VALUE, 0, 10, 5)
    );
  }

  @Test
  public void testValidCropRectangleOnGrayImage() {
    BufferedImage grayImage = new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_GRAY);
    
    // Valid crop rectangle that fits within the image
    BufferedImageLuminanceSource source = new BufferedImageLuminanceSource(grayImage, 2, 2, 5, 5);
    assertEquals(5, source.getWidth());
    assertEquals(5, source.getHeight());
    
    // Should be able to read data without error
    byte[] row = source.getRow(0, null);
    assertEquals(5, row.length);
    
    byte[] matrix = source.getMatrix();
    assertEquals(25, matrix.length);
  }

  @Test
  public void testChainedCropStaysWithinWindow() {
    BufferedImage colorImage = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
    BufferedImageLuminanceSource cropped = new BufferedImageLuminanceSource(colorImage, 3, 3, 4, 4);
    assertThrows(IllegalArgumentException.class, () -> cropped.crop(-1, 0, 2, 2));
    assertThrows(IllegalArgumentException.class, () -> cropped.crop(0, -1, 2, 2));
    assertThrows(IllegalArgumentException.class, () -> cropped.crop(0, 0, 5, 4));
    assertThrows(IllegalArgumentException.class, () -> cropped.crop(0, 0, 4, 5));
    assertEquals(2, cropped.crop(1, 1, 2, 2).getWidth());
  }

  @Test
  public void testAlphaCompositingOverWhite() {
    BufferedImage image = new BufferedImage(4, 1, BufferedImage.TYPE_INT_ARGB);
    image.setRGB(0, 0, 0x00000000); // fully transparent black -> white (255)
    image.setRGB(1, 0, 0x01000000); // nearly transparent black -> nearly white (254)
    image.setRGB(2, 0, 0x80000000); // ~50% transparent black -> mid gray (127)
    image.setRGB(3, 0, 0xFF000000); // opaque black -> black (0)

    BufferedImageLuminanceSource source = new BufferedImageLuminanceSource(image);
    byte[] row = source.getRow(0, null);
    assertEquals(255, row[0] & 0xFF);
    assertEquals(254, row[1] & 0xFF);
    assertEquals(127, row[2] & 0xFF);
    assertEquals(0, row[3] & 0xFF);
  }

  @Test
  public void testRotateCounterClockwise45Dimensions() {
    LuminanceSource oneByOne = new BufferedImageLuminanceSource(
        new BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY)).rotateCounterClockwise45();
    assertEquals(1, oneByOne.getWidth());
    assertEquals(1, oneByOne.getHeight());
    assertEquals(1, oneByOne.getMatrix().length);

    LuminanceSource oddSquare = new BufferedImageLuminanceSource(
        new BufferedImage(5, 5, BufferedImage.TYPE_BYTE_GRAY)).rotateCounterClockwise45();
    assertEquals(5, oddSquare.getWidth());
    assertEquals(5, oddSquare.getHeight());

    LuminanceSource evenSquare = new BufferedImageLuminanceSource(
        new BufferedImage(10, 10, BufferedImage.TYPE_BYTE_GRAY)).rotateCounterClockwise45();
    assertEquals(10, evenSquare.getWidth());
    assertEquals(10, evenSquare.getHeight());
  }
}
