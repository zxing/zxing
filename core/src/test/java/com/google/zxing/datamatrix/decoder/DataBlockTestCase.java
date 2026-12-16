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

package com.google.zxing.datamatrix.decoder;

import org.junit.Assert;
import org.junit.Test;

/**
 * Tests for de-interleaving, in particular the two 144x144 error correction layouts.
 */
public final class DataBlockTestCase extends Assert {

  // 144x144: 1558 data codewords in 10 blocks (8 x 156 + 2 x 155), 62 EC codewords each
  private static final int DATA_CODEWORDS = 1558;

  private static byte[] rawCodewords() {
    byte[] raw = new byte[DATA_CODEWORDS + 10 * 62];
    for (int i = 0; i < raw.length; i++) {
      raw[i] = (byte) i;
    }
    return raw;
  }

  @Test
  public void test144ISOECLayout() throws Exception {
    // ISO/IEC 16022:2024: EC codewords restart at block 1 after the data codewords
    DataBlock[] blocks = DataBlock.getDataBlocks(rawCodewords(),
        Version.getVersionForDimensions(144, 144), false);
    assertEquals(10, blocks.length);
    assertEquals((byte) DATA_CODEWORDS, blocks[0].getCodewords()[156]);
    assertEquals((byte) (DATA_CODEWORDS + 7), blocks[7].getCodewords()[156]);
    assertEquals((byte) (DATA_CODEWORDS + 8), blocks[8].getCodewords()[155]);
    assertEquals((byte) (DATA_CODEWORDS + 9), blocks[9].getCodewords()[155]);
    assertEquals((byte) (DATA_CODEWORDS + 10), blocks[0].getCodewords()[157]);
  }

  @Test
  public void test144LegacyRotatedECLayout() throws Exception {
    // Legacy layout: EC codewords start at block 9 (the two shorter blocks first)
    DataBlock[] blocks = DataBlock.getDataBlocks(rawCodewords(),
        Version.getVersionForDimensions(144, 144), true);
    assertEquals((byte) DATA_CODEWORDS, blocks[8].getCodewords()[155]);
    assertEquals((byte) (DATA_CODEWORDS + 1), blocks[9].getCodewords()[155]);
    assertEquals((byte) (DATA_CODEWORDS + 2), blocks[0].getCodewords()[156]);
    assertEquals((byte) (DATA_CODEWORDS + 9), blocks[7].getCodewords()[156]);
    assertEquals((byte) (DATA_CODEWORDS + 10), blocks[8].getCodewords()[156]);
  }

}
