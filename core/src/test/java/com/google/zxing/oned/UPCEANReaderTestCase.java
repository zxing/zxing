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

import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.common.BitArray;
import org.junit.Assert;
import org.junit.Test;

/**
 * Tests {@link UPCEANReader}.
 */
public final class UPCEANReaderTestCase extends Assert {

  @Test
  public void testTrailingQuietZoneExactEndGuardWidth() throws Exception {
    String code = "5901234123457";
    boolean[] modules = new EAN13Writer().encode(code);

    // Leading and trailing quiet zones equal to the 3-module start/end guard width must be accepted.
    BitArray exactRow = buildRow(modules, 3, 3);
    Result result = new EAN13Reader().decodeRow(0, exactRow, null);
    assertEquals(code, result.getText());

    // One module short of the end guard width must still be rejected.
    BitArray shortRow = buildRow(modules, 3, 2);
    try {
      new EAN13Reader().decodeRow(0, shortRow, null);
      fail("Expected NotFoundException when trailing quiet zone is narrower than end guard");
    } catch (NotFoundException expected) {
      // expected
    }
  }

  private static BitArray buildRow(boolean[] modules, int leftQuietZone, int rightQuietZone) {
    BitArray row = new BitArray(leftQuietZone + modules.length + rightQuietZone);
    for (int i = 0; i < modules.length; i++) {
      if (modules[i]) {
        row.set(leftQuietZone + i);
      }
    }
    return row;
  }

}
