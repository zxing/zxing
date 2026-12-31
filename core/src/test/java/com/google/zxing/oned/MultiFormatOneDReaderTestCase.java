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

package com.google.zxing.oned;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.DecodeHintType;
import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.common.BitArray;
import com.google.zxing.common.BitMatrix;
import org.junit.Assert;
import org.junit.Test;

import java.util.Collections;
import java.util.Map;

/**
 * Tests {@link MultiFormatOneDReader}.
 */
public final class MultiFormatOneDReaderTestCase extends Assert {

  @Test
  public void testAssumeCode39CheckDigitWithoutPossibleFormats() throws NotFoundException {
    Map<DecodeHintType,?> hints =
        Collections.singletonMap(DecodeHintType.ASSUME_CODE_39_CHECK_DIGIT, Boolean.TRUE);
    MultiFormatOneDReader reader = new MultiFormatOneDReader(hints);

    // "CODE39" has mod-43 check digit 'W' (12 + 24 + 13 + 14 + 3 + 9 = 75; 75 % 43 = 32 -> 'W').
    BitArray validRow = encodeCode39Row("CODE39W");
    Result result = reader.decodeRow(0, validRow, hints);
    assertEquals(BarcodeFormat.CODE_39, result.getBarcodeFormat());
    assertEquals("CODE39", result.getText());

    // Invalid check digit 'X' must be rejected when ASSUME_CODE_39_CHECK_DIGIT is set.
    BitArray invalidRow = encodeCode39Row("CODE39X");
    try {
      reader.decodeRow(0, invalidRow, hints);
      fail("Expected NotFoundException for invalid Code 39 check digit");
    } catch (NotFoundException expected) {
      // expected
    }

    // Without ASSUME_CODE_39_CHECK_DIGIT, the trailing character is returned as data.
    Result withoutCheckDigit = new MultiFormatOneDReader(null).decodeRow(0, validRow, null);
    assertEquals(BarcodeFormat.CODE_39, withoutCheckDigit.getBarcodeFormat());
    assertEquals("CODE39W", withoutCheckDigit.getText());
  }

  private static BitArray encodeCode39Row(String contents) {
    BitMatrix matrix = new Code39Writer().encode(contents, BarcodeFormat.CODE_39, 0, 0);
    BitArray row = new BitArray(matrix.getWidth());
    matrix.getRow(0, row);
    return row;
  }

}
