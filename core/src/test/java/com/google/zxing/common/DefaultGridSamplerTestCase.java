/*
 * Copyright 2026 ZXing authors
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

package com.google.zxing.common;

import com.google.zxing.NotFoundException;
import org.junit.Assert;
import org.junit.Test;

/**
 * Tests {@link GridSampler} and {@link DefaultGridSampler} boundary and NaN handling.
 */
public final class DefaultGridSamplerTestCase extends Assert {

  @Test
  public void testCheckAndNudgePointsRejectsNaN() {
    BitMatrix image = new BitMatrix(10, 10);
    assertThrows(NotFoundException.class, () ->
        GridSampler.checkAndNudgePoints(image, new float[] {Float.NaN, 1.0f, 5.0f, 5.0f}));
    assertThrows(NotFoundException.class, () ->
        GridSampler.checkAndNudgePoints(image, new float[] {1.0f, 1.0f, 5.0f, Float.NaN}));
    assertThrows(NotFoundException.class, () ->
        GridSampler.checkAndNudgePoints(image, new float[] {Float.POSITIVE_INFINITY, 1.0f, 5.0f, 5.0f}));
  }

  @Test
  public void testSampleGridRejectsDegenerateNaNTransform() {
    BitMatrix image = new BitMatrix(10, 10);
    image.set(0, 0);
    GridSampler sampler = GridSampler.getInstance();
    // Collinear target points create a singular transform yielding NaN coordinates
    assertThrows(NotFoundException.class, () -> sampler.sampleGrid(
        image, 3, 3,
        0.0f, 0.0f, 3.0f, 0.0f, 3.0f, 3.0f, 0.0f, 3.0f,
        1.0f, 1.0f, 2.0f, 2.0f, 3.0f, 3.0f, 4.0f, 4.0f));
  }

  @Test
  public void testSampleGridRejectsInteriorCrossRowOutOfBounds() {
    BitMatrix image = new BitMatrix(10, 10);
    // Twisted quadrilateral whose endpoints at x=0.5 and x=2.5 (y=0.5) map inside [0, 10)x[0, 10),
    // while the interior point at x=1.5 maps to (48.0, 2.0), which previously aliased into row 3
    // of BitMatrix without throwing ArrayIndexOutOfBoundsException.
    PerspectiveTransform transform = PerspectiveTransform.quadrilateralToQuadrilateral(
        0.0f, 0.0f, 3.0f, 0.0f, 3.0f, 1.0f, 0.0f, 1.0f,
        4.0f, 2.0f, 8.0f, 3.0f, 8.0f, 2.0f, 4.0f, 3.1f);
    float[] points = new float[6];
    transform.transformRow(points, 0.5f);
    assertTrue(points[0] >= 0.0f && points[0] < 10.0f && points[1] >= 0.0f && points[1] < 10.0f);
    assertTrue(points[4] >= 0.0f && points[4] < 10.0f && points[5] >= 0.0f && points[5] < 10.0f);
    assertTrue(points[2] >= 32.0f && points[3] >= 0.0f && points[3] < 10.0f);

    assertThrows(NotFoundException.class, () ->
        GridSampler.getInstance().sampleGrid(image, 3, 1, transform));
  }

}
