/*
 * Copyright 2018 ZXing authors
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

package com.google.zxing.web;

import org.junit.Assert;
import org.junit.Test;

import java.util.Timer;

/**
 * Tests {@link DoSTracker}.
 */
public final class DoSTrackerTestCase extends Assert {

  @Test
  public void testDoS() throws Exception {
    Timer timer = new Timer();
    long timerTimeMS = 500;
    int maxAccessPerTime = 2;
    DoSTracker tracker = new DoSTracker(timer, "test", maxAccessPerTime, timerTimeMS, 3, null);

    // 2 requests allowed per time; 3rd should be banned
    assertFalse(tracker.isBanned("A"));
    assertFalse(tracker.isBanned("A"));
    assertTrue(tracker.isBanned("A"));

    // After max 3 others are tracked, A should be reset/evicted and un-ban
    assertFalse(tracker.isBanned("B"));
    assertFalse(tracker.isBanned("C"));
    assertFalse(tracker.isBanned("D"));
    assertFalse(tracker.isBanned("A"));

    // After building up a ban again, and letting plenty of time elapse, should un-ban
    assertFalse(tracker.isBanned("A"));
    assertTrue(tracker.isBanned("A"));
    Thread.sleep(timerTimeMS * 3);
    assertFalse(tracker.isBanned("A"));

    // Build up a lot of hits
    for (int i = 0; i < maxAccessPerTime * 5; i++) {
      tracker.isBanned("A");
    }
    // After one interval, should still have enough hits to be banned
    Thread.sleep(timerTimeMS * 2);
    assertTrue(tracker.isBanned("A"));
  }

  @Test
  public void testAdaptiveMaxAccessesPerTime() {
    // Normal load with no disallowed entries must not raise the limit to Integer.MAX_VALUE
    assertEquals(60, DoSTracker.computeNewMaxAccessesPerTime(60, 60, 5, Integer.MAX_VALUE, 0.2, 0.9));
    // Normal load with a high disallowed count must not exceed configuredMax
    assertEquals(60, DoSTracker.computeNewMaxAccessesPerTime(40, 60, 30, 500, 0.2, 0.9));
    // Normal load recovers toward disallowed count when below configuredMax
    assertEquals(45, DoSTracker.computeNewMaxAccessesPerTime(30, 60, 20, 45, 0.2, 0.9));
    // High load with no allowed entries steps down by 1 rather than collapsing to 1
    assertEquals(59, DoSTracker.computeNewMaxAccessesPerTime(60, 60, 0, Integer.MAX_VALUE, 1.5, 0.9));
    // High load with only 1 allowed request respects floor (10% of configuredMax)
    assertEquals(6, DoSTracker.computeNewMaxAccessesPerTime(60, 60, 1, Integer.MAX_VALUE, 1.5, 0.9));
    // High load with observed allowed count lowers to that count
    assertEquals(25, DoSTracker.computeNewMaxAccessesPerTime(60, 60, 25, 80, 1.5, 0.9));
  }

}
