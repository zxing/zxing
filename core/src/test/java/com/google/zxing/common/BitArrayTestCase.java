/*
 * Copyright 2007 ZXing authors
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

import org.junit.Assert;
import org.junit.Test;

import java.util.Random;

/**
 * @author Sean Owen
 */
public final class BitArrayTestCase extends Assert {

  @Test
  public void testGetSet() {
    BitArray array = new BitArray(33);
    for (int i = 0; i < 33; i++) {
      assertFalse(array.get(i));
      array.set(i);
      assertTrue(array.get(i));
    }
  }

  @Test
  public void testGetNextSet1() {
    BitArray array = new BitArray(32);
    for (int i = 0; i < array.getSize(); i++) {
      assertEquals(String.valueOf(i), 32, array.getNextSet(i));
    }
    array = new BitArray(33);
    for (int i = 0; i < array.getSize(); i++) {
      assertEquals(String.valueOf(i), 33, array.getNextSet(i));
    }
  }
  
  @Test
  public void testGetNextSet2() {
    BitArray array = new BitArray(33);    
    array.set(31);
    for (int i = 0; i < array.getSize(); i++) {
      assertEquals(String.valueOf(i), i <= 31 ? 31 : 33, array.getNextSet(i));
    }
    array = new BitArray(33);
    array.set(32);
    for (int i = 0; i < array.getSize(); i++) {
      assertEquals(String.valueOf(i), 32, array.getNextSet(i));
    }
  }
  
  @Test
  public void testGetNextSet3() {
    BitArray array = new BitArray(63);    
    array.set(31);
    array.set(32);
    for (int i = 0; i < array.getSize(); i++) {
      int expected;
      if (i <= 31) {
        expected = 31;
      } else if (i == 32) {
        expected = 32;
      } else {
        expected = 63;
      }
      assertEquals(String.valueOf(i), expected, array.getNextSet(i));
    }
  }

  @Test
  public void testGetNextSet4() {
    BitArray array = new BitArray(63);
    array.set(33);
    array.set(40);
    for (int i = 0; i < array.getSize(); i++) {
      int expected;
      if (i <= 33) {
        expected = 33;
      } else if (i <= 40) {
        expected = 40;
      } else {
        expected = 63;
      }
      assertEquals(String.valueOf(i), expected, array.getNextSet(i));
    }
  }
  
  @Test
  public void testGetNextSet5() {
    Random r = new Random(0xDEADBEEF);
    for (int i = 0; i < 10; i++) {
      BitArray array = new BitArray(1 + r.nextInt(100));
      int numSet = r.nextInt(20);
      for (int j = 0; j < numSet; j++) {
        array.set(r.nextInt(array.getSize()));
      }
      int numQueries = r.nextInt(20);
      for (int j = 0; j < numQueries; j++) {
        int query = r.nextInt(array.getSize());
        int expected = query;
        while (expected < array.getSize() && !array.get(expected)) {
          expected++;
        }
        int actual = array.getNextSet(query);
        assertEquals(expected, actual);
      }
    }
  }


  @Test
  public void testSetBulk() {
    BitArray array = new BitArray(64);
    array.setBulk(32, 0xFFFF0000);
    for (int i = 0; i < 48; i++) {
      assertFalse(array.get(i));
    }
    for (int i = 48; i < 64; i++) {
      assertTrue(array.get(i));
    }
  }

  @Test
  public void testSetRange() {
    BitArray array = new BitArray(64);
    array.setRange(28, 36);
    assertFalse(array.get(27));
    for (int i = 28; i < 36; i++) {
      assertTrue(array.get(i));
    }
    assertFalse(array.get(36));
  }

  @Test
  public void testClear() {
    BitArray array = new BitArray(32);
    for (int i = 0; i < 32; i++) {
      array.set(i);
    }
    array.clear();
    for (int i = 0; i < 32; i++) {
      assertFalse(array.get(i));
    }
  }

  @Test
  public void testFlip() {
    BitArray array = new BitArray(32);
    assertFalse(array.get(5));
    array.flip(5);
    assertTrue(array.get(5));
    array.flip(5);
    assertFalse(array.get(5));
  }

  @Test
  public void testGetArray() {
    BitArray array = new BitArray(64);
    array.set(0);
    array.set(63);
    int[] ints = array.getBitArray();
    assertEquals(1, ints[0]);
    assertEquals(Integer.MIN_VALUE, ints[1]);
  }

  @Test
  public void testIsRange() {
    BitArray array = new BitArray(64);
    assertTrue(array.isRange(0, 64, false));
    assertFalse(array.isRange(0, 64, true));
    array.set(32);
    assertTrue(array.isRange(32, 33, true));
    array.set(31);
    assertTrue(array.isRange(31, 33, true));
    array.set(34);
    assertFalse(array.isRange(31, 35, true));
    for (int i = 0; i < 31; i++) {
      array.set(i);
    }
    assertTrue(array.isRange(0, 33, true));
    for (int i = 33; i < 64; i++) {
      array.set(i);
    }
    assertTrue(array.isRange(0, 64, true));
    assertFalse(array.isRange(0, 64, false));
  }

  @Test
  public void reverseAlgorithmTest() {
    int[] oldBits = {128, 256, 512, 6453324, 50934953};
    for (int size = 1; size < 160; size++) {
      int[] newBitsOriginal = reverseOriginal(oldBits.clone(), size);
      BitArray newBitArray = new BitArray(oldBits.clone(), size);
      newBitArray.reverse();
      int[] newBitsNew = newBitArray.getBitArray();
      assertTrue(arraysAreEqual(newBitsOriginal, newBitsNew, size / 32 + 1));
    }
    BitArray empty = new BitArray();
    empty.reverse();
    assertEquals(0, empty.getSize());
  }

  @Test
  public void testClone() {
    BitArray array = new BitArray(32);
    array.clone().set(0);
    assertFalse(array.get(0));
  }

  @Test
  public void testEquals() {
    BitArray a = new BitArray(32);
    BitArray b = new BitArray(32);
    assertEquals(a, b);
    assertEquals(a.hashCode(), b.hashCode());
    assertNotEquals(a, new BitArray(31));
    a.set(16);
    assertNotEquals(a, b);
    assertNotEquals(a.hashCode(), b.hashCode());
    b.set(16);
    assertEquals(a, b);
    assertEquals(a.hashCode(), b.hashCode());
  }

  @Test
  public void testEqualsIgnoresSpareCapacity() {
    BitArray appended = new BitArray();
    BitArray sized = new BitArray(97);
    for (int i = 0; i < 97; i++) {
      boolean bit = i % 3 == 0;
      appended.appendBit(bit);
      if (bit) {
        sized.set(i);
      }
    }
    // Appending grew the backing array beyond what 97 bits need
    assertTrue(appended.getBitArray().length > sized.getBitArray().length);
    assertEquals(appended, sized);
    assertEquals(sized, appended);
    assertEquals(appended.hashCode(), sized.hashCode());
    sized.flip(96);
    assertNotEquals(appended, sized);
    assertNotEquals(sized, appended);
  }

  @Test
  public void testXorIgnoresSpareCapacity() {
    BitArray appended = new BitArray();
    BitArray sized = new BitArray(97);
    for (int i = 0; i < 97; i++) {
      appended.appendBit(i % 3 == 0);
      if (i % 5 == 0) {
        sized.set(i);
      }
    }
    assertTrue(appended.getBitArray().length > sized.getBitArray().length);
    BitArray appendedXorSized = appended.clone();
    appendedXorSized.xor(sized);
    BitArray sizedXorAppended = sized.clone();
    sizedXorAppended.xor(appended);
    for (int i = 0; i < 97; i++) {
      boolean expected = (i % 3 == 0) != (i % 5 == 0);
      assertEquals(expected, appendedXorSized.get(i));
      assertEquals(expected, sizedXorAppended.get(i));
    }
  }

  private static int[] reverseOriginal(int[] oldBits, int size) {
    int[] newBits = new int[oldBits.length];
    for (int i = 0; i < size; i++) {
      if (bitSet(oldBits, size - i - 1)) {
        newBits[i / 32] |= 1 << (i & 0x1F);
      }
    }
    return newBits;
  }

  private static boolean bitSet(int[] bits, int i) {
    return (bits[i / 32] & (1 << (i & 0x1F))) != 0;
  }

  private static boolean arraysAreEqual(int[] left, int[] right, int size) {
    for (int i = 0; i < size; i++) {
      if (left[i] != right[i]) {
        return false;
      }
    }
    return true;
  }

}
