/*
 * Copyright (C) 2026 ZXing authors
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

package com.google.zxing.oned.rss.expanded.decoders;

import com.google.zxing.NotFoundException;
import com.google.zxing.common.BitArray;
import org.junit.Test;

/**
 * Tests {@link AI01392xDecoder} and {@link AI01393xDecoder} length bounds.
 */
public final class AI01392x393xDecoderTest extends AbstractDecoderTest {

  @Test
  public void test392xRejectsTruncatedBitArray() throws Exception {
    // 5-bit encodation method 12 (01100) at bits 1..5 -> AI01392xDecoder requires >= 50 bits
    for (int size : new int[] {48, 49}) {
      BitArray bits = new BitArray(size);
      bits.set(2);
      bits.set(3);
      AbstractExpandedDecoder decoder = AbstractExpandedDecoder.createDecoder(bits);
      assertTrue(decoder instanceof AI01392xDecoder);
      try {
        decoder.parseInformation();
        fail("Expected NotFoundException for " + size + "-bit AI01392x input");
      } catch (NotFoundException expected) {
        // expected
      }
    }
  }

  @Test
  public void test393xRejectsTruncatedBitArray() throws Exception {
    // 5-bit encodation method 13 (01101) at bits 1..5 -> AI01393xDecoder requires >= 60 bits
    for (int size : new int[] {48, 50, 59}) {
      BitArray bits = new BitArray(size);
      bits.set(2);
      bits.set(3);
      bits.set(5);
      AbstractExpandedDecoder decoder = AbstractExpandedDecoder.createDecoder(bits);
      assertTrue(decoder instanceof AI01393xDecoder);
      try {
        decoder.parseInformation();
        fail("Expected NotFoundException for " + size + "-bit AI01393x input");
      } catch (NotFoundException expected) {
        // expected
      }
    }
  }

}
