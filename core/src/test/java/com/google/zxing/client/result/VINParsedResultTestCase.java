/*
 * Copyright 2014 ZXing authors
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


package com.google.zxing.client.result;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.Result;
import org.junit.Assert;
import org.junit.Test;

/**
 * Tests {@link VINParsedResult}.
 */
public final class VINParsedResultTestCase extends Assert {

  @Test
  public void testNotVIN() {
    Result fakeResult = new Result("1M8GDM9A1KP042788", null, null, BarcodeFormat.CODE_39);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertEquals(ParsedResultType.TEXT, result.getType());
    fakeResult = new Result("1M8GDM9AXKP042788", null, null, BarcodeFormat.CODE_128);
    result = ResultParser.parseResult(fakeResult);
    assertEquals(ParsedResultType.TEXT, result.getType());
  }

  @Test
  public void testVIN() {
    doTest("1M8GDM9AXKP042788", "1M8", "GDM9AX", "KP042788", "US", "GDM9A", 1989, 'P', "042788");
    doTest("I1M8GDM9AXKP042788", "1M8", "GDM9AX", "KP042788", "US", "GDM9A", 1989, 'P', "042788");
    doTest("LJCPCBLCX11000237", "LJC", "PCBLCX", "11000237", "CN", "PCBLC", 2001, '1', "000237");
  }

  @Test
  public void testModelYear() {
    // Alphabetic position 7: model year 2010-2039
    doTest("5YJ3E1EA2KF317000", "5YJ", "3E1EA2", "KF317000", "US", "3E1EA", 2019, 'F', "317000");
    doTest("1HGCV1F36LA000123", "1HG", "CV1F36", "LA000123", "US", "CV1F3", 2020, 'A', "000123");
    doTest("2T1BURHE7AC000456", "2T1", "BURHE7", "AC000456", "CA", "BURHE", 2010, 'C', "000456");
    doTest("5YJ3E1EA41F317000", "5YJ", "3E1EA4", "1F317000", "US", "3E1EA", 2031, 'F', "317000");
    // Expanded US WMI range 7F-70 (2010-2039)
    doTest("7SAYGDEE2PF000123", "7SA", "YGDEE2", "PF000123", "US", "YGDEE", 2023, 'F', "000123");
    // Numeric position 7: model year 1980-2009
    doTest("1G4AH690XBG000001", "1G4", "AH690X", "BG000001", "US", "AH690", 1981, 'G', "000001");
    doTest("1FTRW08L81KA00001", "1FT", "RW08L8", "1KA00001", "US", "RW08L", 2001, 'K', "A00001");
    // Non-North American WMIs keep the 1984-2013 window (including A-D -> 2010-2013 and 7A-7E NZ)
    doTest("LJCPCBLCXA1000237", "LJC", "PCBLCX", "A1000237", "CN", "PCBLC", 2010, '1', "000237");
    doTest("7A8GF0B07K0000001", "7A8", "GF0B07", "K0000001", null, "GF0B0", 1989, '0', "000001");
  }

  private static void doTest(String contents,
                             String wmi,
                             String vds,
                             String vis,
                             String country,
                             String attributes,
                             int year,
                             char plant,
                             String sequential) {
    Result fakeResult = new Result(contents, null, null, BarcodeFormat.CODE_39);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertSame(ParsedResultType.VIN, result.getType());
    VINParsedResult vinResult = (VINParsedResult) result;
    assertEquals(wmi, vinResult.getWorldManufacturerID());
    assertEquals(vds, vinResult.getVehicleDescriptorSection());
    assertEquals(vis, vinResult.getVehicleIdentifierSection());
    assertEquals(country, vinResult.getCountryCode());
    assertEquals(attributes, vinResult.getVehicleAttributes());
    assertEquals(year, vinResult.getModelYear());
    assertEquals(plant, vinResult.getPlantCode());
    assertEquals(sequential, vinResult.getSequentialNumber());
  }

}