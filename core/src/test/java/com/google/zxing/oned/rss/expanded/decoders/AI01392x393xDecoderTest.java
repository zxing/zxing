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

import com.google.zxing.FormatException;
import com.google.zxing.NotFoundException;
import com.google.zxing.common.BitArray;
import org.junit.Test;

/**
 * Tests {@link AI01392xDecoder} and {@link AI01393xDecoder}.
 */
public final class AI01392x393xDecoderTest extends AbstractDecoderTest {

  private static final int FNC1 = DecodedNumeric.FNC1;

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

  @Test
  public void test392xAdditionalAIsAfterFNC1() throws Exception {
    // Odd-length price: FNC1 in second digit of numeric pair, followed by (10)12A + alpha FNC1 + (15)991231
    BitArray bits = buildHeader392x(2);
    appendNumeric(bits, 7, 9, 5, FNC1, 1, 0, 1, 2);
    bits.appendBits(0, 4);  // numeric-to-alpha latch
    bits.appendBits(32, 6); // 'A'
    bits.appendBits(15, 5); // alpha FNC1
    bits.appendBits(0, 3);  // alpha-to-numeric latch
    appendNumeric(bits, 1, 5, 9, 9, 1, 2, 3, 1);
    assertEquals("(01)90012345678908(3922)795(10)12A(15)991231",
        AbstractExpandedDecoder.createDecoder(bits).parseInformation());

    // Even-length price: FNC1 in first digit of numeric pair carrying next AI's first digit
    BitArray evenBits = buildHeader392x(2);
    appendNumeric(evenBits, 7, 9, FNC1, 1, 5, 9, 9, 1, 2, 3, 1);
    assertEquals("(01)90012345678908(3922)79(15)991231",
        AbstractExpandedDecoder.createDecoder(evenBits).parseInformation());
  }

  @Test
  public void test392xMaxLengthPriceFollowedByAIWithoutFNC1() throws Exception {
    BitArray bits = buildHeader392x(2);
    // 15-digit max-length price directly followed by (15)991231 with no FNC1
    appendNumeric(bits, 1, 2, 3, 4, 5, 6, 7, 8, 9, 0, 1, 2, 3, 4, 5, 1, 5, 9, 9, 1, 2, 3, 1);
    assertEquals("(01)90012345678908(3922)123456789012345(15)991231",
        AbstractExpandedDecoder.createDecoder(bits).parseInformation());
  }

  @Test
  public void test392xRejectsInvalidTrailingDataAfterMaxLengthPrice() throws Exception {
    BitArray bits = buildHeader392x(2);
    appendNumeric(bits, 1, 2, 3, 4, 5, 6, 7, 8, 9, 0, 1, 2, 3, 4, 5, 8, 8, 8, 8);
    try {
      AbstractExpandedDecoder.createDecoder(bits).parseInformation();
      fail("Expected NotFoundException for invalid trailing AI after max-length AI 392x price");
    } catch (NotFoundException expected) {
      // expected
    }
  }

  @Test
  public void test393xAdditionalAIsAfterFNC1() throws Exception {
    // Leading-zero currency (040), even-length price (1234), FNC1 in first digit of pair + (15)991231
    BitArray bits = buildHeader393x(2, 40);
    appendNumeric(bits, 1, 2, 3, 4, FNC1, 1, 5, 9, 9, 1, 2, 3, 1);
    assertEquals("(01)90012345678908(3932)0401234(15)991231",
        AbstractExpandedDecoder.createDecoder(bits).parseInformation());

    // Currency 840, odd-length price (795), FNC1 in second digit of pair + (10)12A
    BitArray alphaBits = buildHeader393x(2, 840);
    appendNumeric(alphaBits, 7, 9, 5, FNC1, 1, 0, 1, 2);
    alphaBits.appendBits(0, 4);  // numeric-to-alpha latch
    alphaBits.appendBits(32, 6); // 'A'
    assertEquals("(01)90012345678908(3932)840795(10)12A",
        AbstractExpandedDecoder.createDecoder(alphaBits).parseInformation());
  }

  @Test
  public void test393xMaxLengthPriceFollowedByAIWithoutFNC1() throws Exception {
    BitArray bits = buildHeader393x(2, 840);
    // 3-digit currency + 15-digit max-length price directly followed by (15)991231 with no FNC1
    appendNumeric(bits, 1, 2, 3, 4, 5, 6, 7, 8, 9, 0, 1, 2, 3, 4, 5, 1, 5, 9, 9, 1, 2, 3, 1);
    assertEquals("(01)90012345678908(3932)840123456789012345(15)991231",
        AbstractExpandedDecoder.createDecoder(bits).parseInformation());
  }

  @Test
  public void test393xCurrencyBounds() throws Exception {
    BitArray maxValid = buildHeader393x(2, 999);
    appendNumeric(maxValid, 1, 2, 3);
    assertEquals("(01)90012345678908(3932)999123",
        AbstractExpandedDecoder.createDecoder(maxValid).parseInformation());

    BitArray outOfRange = buildHeader393x(2, 1000);
    appendNumeric(outOfRange, 1, 2, 3);
    try {
      AbstractExpandedDecoder.createDecoder(outOfRange).parseInformation();
      fail("Expected FormatException for currency code >= 1000");
    } catch (FormatException expected) {
      // expected
    }
  }

  private static BitArray buildHeader392x(int lastDigit) {
    BitArray bits = new BitArray();
    bits.appendBits(0, 1);  // linkage flag
    bits.appendBits(12, 5); // encodation method 01100
    bits.appendBits(0, 2);  // variable length symbol indicator
    appendGtin90012345678908(bits);
    bits.appendBits(lastDigit, 2);
    return bits;
  }

  private static BitArray buildHeader393x(int lastDigit, int currency) {
    BitArray bits = new BitArray();
    bits.appendBits(0, 1);  // linkage flag
    bits.appendBits(13, 5); // encodation method 01101
    bits.appendBits(0, 2);  // variable length symbol indicator
    appendGtin90012345678908(bits);
    bits.appendBits(lastDigit, 2);
    bits.appendBits(currency, 10);
    return bits;
  }

  private static void appendGtin90012345678908(BitArray bits) {
    bits.appendBits(1, 10);
    bits.appendBits(234, 10);
    bits.appendBits(567, 10);
    bits.appendBits(890, 10);
  }

  private static void appendNumeric(BitArray bits, int... digits) {
    int i = 0;
    while (i + 1 < digits.length) {
      bits.appendBits(11 * digits[i] + digits[i + 1] + 8, 7);
      i += 2;
    }
    if (i < digits.length) {
      int last = digits[i];
      bits.appendBits(last == FNC1 ? 0 : last + 1, 4);
    }
  }

}
