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

import org.junit.Assert;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Tests {@link ECIEncoderSet}.
 */
public final class ECIEncoderSetTestCase extends Assert {

  @Test
  public void testConcurrentUse() throws Exception {
    // No single-byte charset can encode the emoji, so every one of them is tried before falling back to Unicode
    String input = "Table 5 \uD83C\uDF55 \u041F\u0438\u0446\u0446\u0430";
    int threads = 4;
    CyclicBarrier start = new CyclicBarrier(threads);
    Callable<Void> task = () -> {
      start.await();
      for (int i = 0; i < 1000; i++) {
        ECIEncoderSet encoders = new ECIEncoderSet(input, null, -1);
        assertEquals(4, encoders.length());
        assertEquals("ISO-8859-1", encoders.getCharsetName(0));
        assertEquals("ISO-8859-5", encoders.getCharsetName(1));
        assertEquals("UTF-8", encoders.getCharsetName(2));
        assertEquals("UTF-16BE", encoders.getCharsetName(3));
      }
      return null;
    };
    ExecutorService executor = Executors.newFixedThreadPool(threads);
    try {
      List<Future<Void>> results = new ArrayList<>();
      for (int i = 0; i < threads; i++) {
        results.add(executor.submit(task));
      }
      for (Future<Void> result : results) {
        result.get();
      }
    } finally {
      executor.shutdownNow();
    }
  }
}
