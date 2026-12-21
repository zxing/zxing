/*
 * Copyright 2012 ZXing authors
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

package com.google.zxing.pdf417.decoder.ec;

import com.google.zxing.ChecksumException;

import org.junit.Test;

import java.util.Random;

/**
 * @author Sean Owen
 */
public final class ErrorCorrectionTestCase extends AbstractErrorCorrectionTestCase {

  private static final int[] PDF417_TEST = {
      48, 901, 56, 141, 627, 856, 330, 69, 244, 900, 852, 169, 843, 895, 852, 895, 913, 154, 845, 778, 387, 89, 869,
      901, 219, 474, 543, 650, 169, 201, 9, 160, 35, 70, 900, 900, 900, 900, 900, 900, 900, 900, 900, 900, 900, 900,
      900, 900};
  private static final int[] PDF417_TEST_WITH_EC = {
      48, 901, 56, 141, 627, 856, 330, 69, 244, 900, 852, 169, 843, 895, 852, 895, 913, 154, 845, 778, 387, 89, 869,
      901, 219, 474, 543, 650, 169, 201, 9, 160, 35, 70, 900, 900, 900, 900, 900, 900, 900, 900, 900, 900, 900, 900,
      900, 900, 769, 843, 591, 910, 605, 206, 706, 917, 371, 469, 79, 718, 47, 777, 249, 262, 193, 620, 597, 477, 450,
      806, 908, 309, 153, 871, 686, 838, 185, 674, 68, 679, 691, 794, 497, 479, 234, 250, 496, 43, 347, 582, 882, 536,
      322, 317, 273, 194, 917, 237, 420, 859, 340, 115, 222, 808, 866, 836, 417, 121, 833, 459, 64, 159};
  private static final int ECC_BYTES = PDF417_TEST_WITH_EC.length - PDF417_TEST.length;
  private static final int ERROR_LIMIT = ECC_BYTES;
  private static final int MAX_ERRORS = ERROR_LIMIT / 2;
  private static final int ERASURE_CAPACITY = ECC_BYTES - 2;
  private static final int MAX_ERASURES = ERASURE_CAPACITY;

  private final ErrorCorrection ec = new ErrorCorrection();

  @Test
  public void testNoError() throws ChecksumException {
    int[] received = PDF417_TEST_WITH_EC.clone();
    // no errors
    checkDecode(received);
  }

  @Test
  public void testOneError() throws ChecksumException {
    Random random = getRandom();
    for (int i = 0; i < PDF417_TEST_WITH_EC.length; i++) {
      int[] received = PDF417_TEST_WITH_EC.clone();
      received[i] = random.nextInt(256);
      checkDecode(received);
    }
  }

  @Test
  public void testMaxErrors() throws ChecksumException {
    Random random = getRandom();
    for (int testIterations = 0; testIterations < 100; testIterations++) { // # iterations is kind of arbitrary
      int[] received = PDF417_TEST_WITH_EC.clone();
      corrupt(received, MAX_ERRORS, random);
      checkDecode(received);
    }
  }

  @Test
  public void testTooManyErrors() {
    int[] received = PDF417_TEST_WITH_EC.clone();
    Random random = getRandom();
    corrupt(received, MAX_ERRORS + 1, random);
    try {
      checkDecode(received);
      fail("Should not have decoded");
    } catch (ChecksumException ce) {
      // good
    }
  }

  @Test
  public void testMaxErasures() throws ChecksumException {
    Random random = getRandom();
    for (int testIterations = 0; testIterations < 100; testIterations++) {
      int[] received = PDF417_TEST_WITH_EC.clone();
      int[] erasures = erase(received, MAX_ERASURES, random);
      checkDecode(received, erasures);
    }
  }

  @Test
  public void testTooManyErasures() {
    int[] received = PDF417_TEST_WITH_EC.clone();
    Random random = getRandom();
    int[] erasures = erase(received, MAX_ERASURES + 1, random);
    int[] original = received.clone();
    try {
      ec.decode(received, ECC_BYTES, erasures);
      fail("Should not have decoded with too many erasures");
    } catch (ChecksumException expected) {
      assertArrayEquals("received array must not be mutated on failure", original, received);
    }
  }

  @Test
  public void testErrorsAndErasuresBoundary() throws ChecksumException {
    Random random = getRandom();
    // Test every erasure count from 0 to MAX_ERASURES:
    // pure errors (e = 0) allow 2v <= ECC_BYTES; erasure-assisted decoding reserves 2 EC codewords
    // so 2v + e <= ERASURE_CAPACITY.
    for (int e = 0; e <= MAX_ERASURES; e++) {
      int capacity = e == 0 ? ECC_BYTES : ERASURE_CAPACITY;
      int maxUnknownErrors = (capacity - e) / 2;
      for (int trial = 0; trial < 3; trial++) {
        int[] received = PDF417_TEST_WITH_EC.clone();
        int[] erasures = erase(received, e, random);
        corruptDisjoint(received, erasures, maxUnknownErrors, random);
        checkDecode(received, erasures);
      }
    }
  }

  @Test
  public void testErrorsAndErasuresOverCapacityRejected() {
    Random random = getRandom();
    for (int e : new int[] { 0, 1, 2, 5, 6, MAX_ERASURES - 3, MAX_ERASURES - 2, MAX_ERASURES - 1, MAX_ERASURES }) {
      int capacity = e == 0 ? ECC_BYTES : ERASURE_CAPACITY;
      int tooManyErrors = (capacity - e) / 2 + 1;
      int[] received = PDF417_TEST_WITH_EC.clone();
      int[] erasures = erase(received, e, random);
      corruptDisjoint(received, erasures, tooManyErrors, random);
      int[] original = received.clone();
      try {
        ec.decode(received, ECC_BYTES, erasures);
        fail("Should have rejected e=" + e + ", v=" + tooManyErrors);
      } catch (ChecksumException expected) {
        assertArrayEquals("received array must not be mutated on failure", original, received);
      }
    }
  }

  @Test
  public void testMisdecodeReserveRejectsOverCapacityRepeatedly() {
    // Regression test for issue #2230: without a misdecode reserve, e = ECC_BYTES - 2 with >= 2
    // unknown errors is falsely accepted ~5% of the time on this 112-codeword block.
    Random random = getRandom();
    for (int[] config : new int[][] { { 62, 1 }, { 62, 2 }, { 62, 3 }, { 60, 2 }, { 60, 3 }, { 60, 4 } }) {
      int e = config[0];
      int v = config[1];
      for (int trial = 0; trial < 500; trial++) {
        int[] received = PDF417_TEST_WITH_EC.clone();
        int[] erasures = erase(received, e, random);
        corruptDisjoint(received, erasures, v, random);
        int[] original = received.clone();
        try {
          ec.decode(received, ECC_BYTES, erasures);
          fail("Should have rejected e=" + e + ", v=" + v + " on trial " + trial);
        } catch (ChecksumException expected) {
          assertArrayEquals("received array must not be mutated on failure", original, received);
        }
      }
    }
  }

  @Test
  public void testECLevel0AndLevel1Limits() throws ChecksumException {
    // EC level 0 (R = 2): error detection only; 0 errors/erasures allowed
    int[] level0 = buildZeroSyndromeCodeword(24, 2);
    int[] clean = level0.clone();
    assertEquals(0, ec.decode(clean, 2, null));
    assertArrayEquals(level0, clean);
    assertEquals(0, ec.decode(clean, 2, new int[0]));

    // 1 unknown error at EC level 0 must be rejected
    int[] level0OneError = level0.clone();
    level0OneError[5] = (level0OneError[5] + 1) % ModulusGF.PDF417_GF.getSize();
    int[] level0OneErrorOrig = level0OneError.clone();
    try {
      ec.decode(level0OneError, 2, null);
      fail("Expected ChecksumException for 1 error at EC level 0");
    } catch (ChecksumException expected) {
      assertArrayEquals(level0OneErrorOrig, level0OneError);
    }

    // 1 erasure at EC level 0 must be rejected (both corrupted and untouched/zero-syndrome)
    int[] level0OneErasure = level0.clone();
    level0OneErasure[5] = (level0OneErasure[5] + 1) % ModulusGF.PDF417_GF.getSize();
    try {
      ec.decode(level0OneErasure, 2, new int[] { 5 });
      fail("Expected ChecksumException for 1 corrupted erasure at EC level 0");
    } catch (ChecksumException expected) {
      // expected
    }
    try {
      ec.decode(level0.clone(), 2, new int[] { 5 });
      fail("Expected ChecksumException for 1 zero-syndrome erasure at EC level 0");
    } catch (ChecksumException expected) {
      // expected
    }

    // EC level 1 (R = 4): capacity = 2 (1 error or 2 erasures)
    int[] level1 = buildZeroSyndromeCodeword(24, 4);
    Random random = getRandom();
    for (int e = 0; e <= 2; e++) {
      int maxV = (2 - e) / 2;
      int[] received = level1.clone();
      int[] erasures = erase(received, e, random);
      corruptDisjoint(received, erasures, maxV, random);
      ec.decode(received, 4, erasures);
      assertArrayEquals(level1, received);
    }
    // Over capacity at EC level 1: 2 errors, 2 erasures + 1 error, and 3 erasures must all fail
    for (int[] over : new int[][] { { 0, 2 }, { 1, 1 }, { 2, 1 }, { 3, 0 } }) {
      int[] received = level1.clone();
      int[] erasures = erase(received, over[0], random);
      corruptDisjoint(received, erasures, over[1], random);
      int[] original = received.clone();
      try {
        ec.decode(received, 4, erasures);
        fail("Expected ChecksumException for EC level 1 with e=" + over[0] + ", v=" + over[1]);
      } catch (ChecksumException expected) {
        assertArrayEquals(original, received);
      }
    }
  }

  @Test
  public void testZeroSyndromeErasureValidation() throws ChecksumException {
    // Valid codeword with <= MAX_ERASURES unique valid erasures (including duplicates) succeeds with 0 corrections
    int[] validErasures = new int[MAX_ERASURES + 5];
    for (int i = 0; i < validErasures.length; i++) {
      validErasures[i] = i % MAX_ERASURES;
    }
    int[] received = PDF417_TEST_WITH_EC.clone();
    assertEquals(0, ec.decode(received, ECC_BYTES, validErasures));
    assertArrayEquals(PDF417_TEST_WITH_EC, received);

    // Zero-syndrome codeword with > MAX_ERASURES unique erasures must be rejected
    int[] tooManyErasures = new int[MAX_ERASURES + 1];
    for (int i = 0; i < tooManyErasures.length; i++) {
      tooManyErasures[i] = i;
    }
    try {
      ec.decode(new int[PDF417_TEST_WITH_EC.length], ECC_BYTES, tooManyErasures);
      fail("Expected ChecksumException for > MAX_ERASURES on zero-syndrome codeword");
    } catch (ChecksumException expected) {
      // expected
    }

    // Zero-syndrome codeword with out-of-bounds erasure index must be rejected
    for (int badIndex : new int[] { -1, PDF417_TEST_WITH_EC.length }) {
      try {
        ec.decode(PDF417_TEST_WITH_EC.clone(), ECC_BYTES, new int[] { badIndex });
        fail("Expected ChecksumException for out-of-bounds erasure " + badIndex);
      } catch (ChecksumException expected) {
        // expected
      }
    }
  }

  @Test
  public void testDuplicateAndZeroMagnitudeErasures() throws ChecksumException {
    Random random = getRandom();
    int[] received = PDF417_TEST_WITH_EC.clone();
    int[] unique = erase(received, 10, random);
    // Leave one erased slot untouched (already correct value -> zero magnitude)
    received[unique[0]] = PDF417_TEST_WITH_EC[unique[0]];
    // Duplicate several erasure indices; total length exceeds MAX_ERASURES but unique count is 10
    int[] withDuplicates = new int[MAX_ERASURES + 5];
    for (int i = 0; i < withDuplicates.length; i++) {
      withDuplicates[i] = unique[i % unique.length];
    }
    int corrected = ec.decode(received, ECC_BYTES, withDuplicates);
    assertTrue("Expected at most 9 non-zero corrections, got " + corrected, corrected <= 9);
    assertArrayEquals(PDF417_TEST_WITH_EC, received);
  }

  @Test
  public void testSmallECCodewordsOddEvenBoundaries() throws ChecksumException {
    // Verify EC level 2 (R = 8): pure errors (e = 0) allow v <= 4; erasure-assisted decoding
    // reserves 2 EC codewords so 2v + e <= 6 (including e = 3, v = 1)
    int r = 8;
    int erasureCapacity = r - 2;
    int[] validCodeword = buildZeroSyndromeCodeword(24, r);
    Random random = getRandom();
    for (int e = 0; e <= erasureCapacity; e++) {
      int maxV = ((e == 0 ? r : erasureCapacity) - e) / 2;
      for (int trial = 0; trial < 20; trial++) {
        int[] received = validCodeword.clone();
        int[] erasures = erase(received, e, random);
        corruptDisjoint(received, erasures, maxV, random);
        ec.decode(received, r, erasures);
        assertArrayEquals(validCodeword, received);
      }
    }
    // Over capacity (including e = 0, v = 5; e = 3, v = 2; e = 5, v = 1; e = 6, v = 1; e = 7, v = 0)
    // must fail without mutating received
    for (int[] over : new int[][] { { 0, 5 }, { 3, 2 }, { 5, 1 }, { 6, 1 }, { 7, 0 } }) {
      int[] received = validCodeword.clone();
      int[] erasures = erase(received, over[0], random);
      corruptDisjoint(received, erasures, over[1], random);
      int[] original = received.clone();
      try {
        ec.decode(received, r, erasures);
        fail("Expected ChecksumException for e=" + over[0] + ", v=" + over[1] + " with R=" + r);
      } catch (ChecksumException expected) {
        assertArrayEquals(original, received);
      }
    }
  }

  private static void corruptDisjoint(int[] received, int[] excluded, int howMany, Random random) {
    java.util.BitSet used = new java.util.BitSet(received.length);
    for (int idx : excluded) {
      used.set(idx);
    }
    for (int i = 0; i < howMany; i++) {
      int pos = random.nextInt(received.length);
      if (used.get(pos)) {
        i--;
      } else {
        used.set(pos);
        received[pos] = (received[pos] + 1 + random.nextInt(928)) % 929;
      }
    }
  }

  private static int[] buildZeroSyndromeCodeword(int length, int numECCodewords) {
    ModulusGF field = ModulusGF.PDF417_GF;
    ModulusPoly g = field.getOne();
    for (int i = 1; i <= numECCodewords; i++) {
      g = g.multiply(new ModulusPoly(field, new int[] { 1, field.subtract(0, field.exp(i)) }));
    }
    int[] coeffs = g.getCoefficients();
    int[] codeword = new int[length];
    // Simple non-zero multiple of g(x): (1 + 2x + 3x^2) * g(x)
    ModulusPoly msg = new ModulusPoly(field, new int[] { 3, 2, 1 }).multiply(g);
    int[] msgCoeffs = msg.getCoefficients();
    System.arraycopy(msgCoeffs, 0, codeword, length - msgCoeffs.length, msgCoeffs.length);
    assertTrue(coeffs.length == numECCodewords + 1);
    return codeword;
  }

  @Test
  public void testOversizedReceived() {
    // A received array of length >= field.getSize() would alias modulo (field.getSize() - 1)
    // or index past the exponent table; it must be rejected instead of throwing AIOOBE.
    for (int length : new int[] { ModulusGF.PDF417_GF.getSize(), ModulusGF.PDF417_GF.getSize() + 1 }) {
      int[] received = new int[length];
      System.arraycopy(PDF417_TEST_WITH_EC, 0, received, 0, PDF417_TEST_WITH_EC.length);
      received[10] = (received[10] + 1) % ModulusGF.PDF417_GF.getSize(); // force a non-zero syndrome
      try {
        ec.decode(received, ECC_BYTES, new int[] {0});
        fail("Should not have decoded for length " + length);
      } catch (ChecksumException ce) {
        // good
      }
    }
  }

  @Test
  public void testInvalidCodewordAndErasureValues() {
    int[] negative = PDF417_TEST_WITH_EC.clone();
    negative[0] = -1;
    try {
      ec.decode(negative, ECC_BYTES, null);
      fail("Should not have decoded negative codeword");
    } catch (ChecksumException expected) {
      // good
    }

    int[] outOfRange = PDF417_TEST_WITH_EC.clone();
    outOfRange[0] = ModulusGF.PDF417_GF.getSize();
    try {
      ec.decode(outOfRange, ECC_BYTES, null);
      fail("Should not have decoded out-of-range codeword");
    } catch (ChecksumException expected) {
      // good
    }

    int[] corrupted = PDF417_TEST_WITH_EC.clone();
    corrupted[0] = (corrupted[0] + 1) % ModulusGF.PDF417_GF.getSize();
    try {
      ec.decode(corrupted, ECC_BYTES, new int[] { corrupted.length });
      fail("Should not have decoded with out-of-bounds erasure");
    } catch (ChecksumException expected) {
      // good
    }
  }

  @Test
  public void testRejectZeroIterationNonCodeword() {
    // S(x) = 1 with R = 8 has deg(S) = 0 < R/2; must be rejected rather than returning 0.
    int[] syndromes = { 1, 0, 0, 0, 0, 0, 0, 0 };
    int[] received = buildVectorWithSyndromes(20, syndromes);
    int[] original = received.clone();
    try {
      ec.decode(received, syndromes.length, null);
      fail("Should not have accepted non-codeword");
    } catch (ChecksumException expected) {
      assertArrayEquals(original, received);
    }
  }

  @Test
  public void testAtomicFailureOnBadErrorLocation() {
    // 2 errors: one in-bounds (power 2 -> index 7) and one out-of-bounds (power 15 -> index -6).
    ModulusGF field = ModulusGF.PDF417_GF;
    int e1 = 5;
    int e2 = 7;
    int[] syndromes = new int[6];
    for (int k = 0; k < syndromes.length; k++) {
      int term1 = field.multiply(e1, field.exp((2 * (k + 1)) % (field.getSize() - 1)));
      int term2 = field.multiply(e2, field.exp((15 * (k + 1)) % (field.getSize() - 1)));
      syndromes[k] = field.add(term1, term2);
    }
    int[] received = buildVectorWithSyndromes(10, syndromes);
    int[] original = received.clone();
    try {
      ec.decode(received, syndromes.length, null);
      fail("Should not have decoded with out-of-bounds error location");
    } catch (ChecksumException expected) {
      assertArrayEquals("received array must not be mutated on failure", original, received);
    }
  }

  private static int[] buildVectorWithSyndromes(int length, int[] syndromes) {
    ModulusGF field = ModulusGF.PDF417_GF;
    int r = syndromes.length;
    int[] points = new int[r];
    for (int k = 0; k < r; k++) {
      points[k] = field.exp(k + 1);
    }
    ModulusPoly result = field.getZero();
    for (int j = 0; j < r; j++) {
      if (syndromes[j] == 0) {
        continue;
      }
      ModulusPoly basis = field.getOne();
      int denom = 1;
      for (int k = 0; k < r; k++) {
        if (k != j) {
          basis = basis.multiply(new ModulusPoly(field, new int[] { 1, field.subtract(0, points[k]) }));
          denom = field.multiply(denom, field.subtract(points[j], points[k]));
        }
      }
      int scale = field.multiply(syndromes[j], field.inverse(denom));
      result = result.add(basis.multiply(scale));
    }
    int[] vector = new int[length];
    int[] coeffs = result.getCoefficients();
    System.arraycopy(coeffs, 0, vector, length - coeffs.length, coeffs.length);
    return vector;
  }

  private void checkDecode(int[] received) throws ChecksumException {
    checkDecode(received, new int[0]);
  }

  private void checkDecode(int[] received, int[] erasures) throws ChecksumException {
    ec.decode(received, ECC_BYTES, erasures);
    for (int i = 0; i < PDF417_TEST.length; i++) {
      assertEquals(received[i], PDF417_TEST[i]);
    }
  }

}
