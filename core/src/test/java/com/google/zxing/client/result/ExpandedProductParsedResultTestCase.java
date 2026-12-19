/*
 * Copyright (C) 2010 ZXing authors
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

/*
 * These authors would like to acknowledge the Spanish Ministry of Industry,
 * Tourism and Trade, for the support in the project TSI020301-2008-2
 * "PIRAmIDE: Personalizable Interactions with Resources on AmI-enabled
 * Mobile Dynamic Environments", led by Treelogic
 * ( http://www.treelogic.com/ ):
 *
 *   http://www.piramidepse.com/
 */

package com.google.zxing.client.result;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.Result;
import org.junit.Assert;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

/**
 * @author Antonio Manuel Benjumea Conde, Servinform, S.A.
 * @author Agustín Delgado, Servinform, S.A.
 */
public final class ExpandedProductParsedResultTestCase extends Assert {

  @Test
  public void testRSSExpanded() {
    Map<String,String> uncommonAIs = new HashMap<>();
    uncommonAIs.put("123", "544654");
    Result result =
        new Result("(01)66546(13)001205(3932)4455(3102)6544(123)544654", null, null, BarcodeFormat.RSS_EXPANDED);
    ExpandedProductParsedResult o = new ExpandedProductResultParser().parse(result);
    assertNotNull(o);
    assertEquals("66546", o.getProductID());
    assertNull(o.getSscc());
    assertNull(o.getLotNumber());
    assertNull(o.getProductionDate());
    assertEquals("001205", o.getPackagingDate());
    assertNull(o.getBestBeforeDate());
    assertNull(o.getExpirationDate());
    assertEquals("6544", o.getWeight());
    assertEquals("KG", o.getWeightType());
    assertEquals("2", o.getWeightIncrement());
    assertEquals("5", o.getPrice());
    assertEquals("2", o.getPriceIncrement());
    assertEquals("445", o.getPriceCurrency());
    assertEquals(uncommonAIs, o.getUncommonAIs());
  }

  @Test
  public void testEqualsAndHashCode() {
    // production, packaging, best before and expiration date
    for (String ai : new String[] {"11", "13", "15", "17"}) {
      ExpandedProductParsedResult result = parse("(01)66546(" + ai + ")001205");
      ExpandedProductParsedResult same = parse("(01)66546(" + ai + ")001205");
      assertEquals(result, same);
      assertEquals(result.hashCode(), same.hashCode());
      ExpandedProductParsedResult otherDate = parse("(01)66546(" + ai + ")001206");
      assertNotEquals(result, otherDate);
      assertNotEquals(result.hashCode(), otherDate.hashCode());
      ExpandedProductParsedResult noDate = parse("(01)66546");
      assertNotEquals(result, noDate);
      assertNotEquals(noDate, result);
    }
  }

  @Test
  public void testUnterminatedAI() {
    // an AI that is not closed by ')' must not match, rather than read past the end of the text
    ExpandedProductResultParser parser = new ExpandedProductResultParser();
    assertNull(parser.parse(new Result("(99", null, null, BarcodeFormat.RSS_EXPANDED)));
    assertNull(parser.parse(new Result("(", null, null, BarcodeFormat.RSS_EXPANDED)));
    // a valid prefix followed by a truncated final AI must parse without throwing
    assertNotNull(parser.parse(new Result("(01)66546(13)001205(3932", null, null, BarcodeFormat.RSS_EXPANDED)));
  }

  @Test
  public void testEmptyAIRejectedAndPreservedInValue() {
    ExpandedProductResultParser parser = new ExpandedProductResultParser();
    assertNull(parser.parse(new Result("()123", null, null, BarcodeFormat.RSS_EXPANDED)));

    ExpandedProductParsedResult withParens = parse("(10)ABC()DEF");
    assertNotNull(withParens);
    assertEquals("ABC()DEF", withParens.getLotNumber());
    assertTrue(withParens.getUncommonAIs().isEmpty());
  }

  @Test(timeout = 5000L)
  public void testNoQuadraticParsingOnOpenParens() {
    StringBuilder sb = new StringBuilder(100004);
    sb.append("(10)");
    for (int i = 0; i < 100000; i++) {
      sb.append('(');
    }
    ExpandedProductParsedResult parsed = parse(sb.toString());
    assertNotNull(parsed);
    assertEquals(100000, parsed.getLotNumber().length());
  }

  @Test
  public void testPriceWithAnyDecimalPosition() {
    // GS1 defines 392n and 393n for n = 0..9, the last digit being the implied decimal position
    for (int n = 0; n <= 9; n++) {
      ExpandedProductParsedResult o = parse("(01)66546(392" + n + ")1234");
      assertEquals("1234", o.getPrice());
      assertEquals(String.valueOf(n), o.getPriceIncrement());
      assertNull(o.getPriceCurrency());
      assertTrue(o.getUncommonAIs().isEmpty());

      o = parse("(01)66546(393" + n + ")9781234");
      assertEquals("1234", o.getPrice());
      assertEquals(String.valueOf(n), o.getPriceIncrement());
      assertEquals("978", o.getPriceCurrency());
      assertTrue(o.getUncommonAIs().isEmpty());
    }
  }

  private static ExpandedProductParsedResult parse(String text) {
    return new ExpandedProductResultParser().parse(new Result(text, null, null, BarcodeFormat.RSS_EXPANDED));
  }

}
