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

package com.google.zxing.qrcode.detector;

import com.google.zxing.NotFoundException;
import com.google.zxing.common.BitMatrix;
import org.junit.Assert;
import org.junit.Test;

/**
 * Tests {@link Detector}.
 */
public final class DetectorTestCase extends Assert {

  @Test(expected = NotFoundException.class)
  public void testNaNModuleSizeThrowsNotFoundException() throws Exception {
    // An all-white matrix causes sizeOfBlackWhiteBlackRun() to return Float.NaN;
    // processFinderPatternInfo() must reject NaN with NotFoundException rather than FormatException.
    BitMatrix empty = new BitMatrix(21, 21);
    FinderPattern[] patterns = {
        new FinderPattern(3.5f, 17.5f, 1.0f),
        new FinderPattern(3.5f, 3.5f, 1.0f),
        new FinderPattern(17.5f, 3.5f, 1.0f)
    };
    FinderPatternInfo info = new FinderPatternInfo(patterns);
    new Detector(empty).processFinderPatternInfo(info);
  }

}
