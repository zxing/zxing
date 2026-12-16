/*
 * Copyright 2006 Jeremias Maerki.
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

package com.google.zxing.datamatrix.encoder;

import com.google.zxing.common.reedsolomon.GenericGF;
import com.google.zxing.common.reedsolomon.ReedSolomonDecoder;
import org.junit.Assert;
import org.junit.Test;

/**
 * Tests for the ECC200 error correction.
 */
public final class ErrorCorrectionTestCase extends Assert {

  @Test
  public void testRS() {
    //Sample from Annexe R in ISO/IEC 16022:2000(E)
    char[] cw = {142, 164, 186};
    SymbolInfo symbolInfo = SymbolInfo.lookup(3);
    CharSequence s = ErrorCorrection.encodeECC200(String.valueOf(cw), symbolInfo);
    assertEquals("142 164 186 114 25 5 88 102", HighLevelEncodeTestCase.visualize(s));

    //"A" encoded (ASCII encoding + 2 padding characters)
    cw = new char[]{66, 129, 70};
    s = ErrorCorrection.encodeECC200(String.valueOf(cw), symbolInfo);
    assertEquals("66 129 70 138 234 82 82 95", HighLevelEncodeTestCase.visualize(s));
  }


  @Test
  public void test144ECStartsAtBlock1() throws Exception {
    // ISO/IEC 16022:2024 Annex A: for 144x144, error correction codewords restart
    // at block 1 after the 1558 data codewords (not at block 9 as in the legacy
    // rotated layout). Verify by Reed-Solomon checking each block de-interleaved
    // in that order: 8 blocks of 156 data + 62 EC, then 2 blocks of 155 + 62.
    SymbolInfo symbolInfo = SymbolInfo.lookup(1558);
    assertEquals(144, symbolInfo.getSymbolWidth());
    StringBuilder data = new StringBuilder();
    for (int i = 0; i < 1558; i++) {
      data.append((char) ((i * 37 + 11) & 0xFF));
    }
    String encoded = ErrorCorrection.encodeECC200(data.toString(), symbolInfo);
    assertEquals(1558 + 10 * 62, encoded.length());
    ReedSolomonDecoder rsDecoder = new ReedSolomonDecoder(GenericGF.DATA_MATRIX_FIELD_256);
    for (int block = 0; block < 10; block++) {
      int numData = block < 8 ? 156 : 155;
      int[] codewords = new int[numData + 62];
      int pos = 0;
      for (int i = block; i < 1558; i += 10) {
        codewords[pos++] = encoded.charAt(i);
      }
      assertEquals(numData, pos);
      for (int e = 0; e < 62; e++) {
        codewords[pos++] = encoded.charAt(1558 + e * 10 + block);
      }
      assertEquals(0, rsDecoder.decodeWithECCount(codewords, 62));
    }
  }
}
