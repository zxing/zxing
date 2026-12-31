/*
 * Copyright 2008 ZXing authors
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

package com.google.zxing.datamatrix;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.Binarizer;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.Dimension;
import com.google.zxing.EncodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.ResultMetadataType;
import com.google.zxing.common.BitArray;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.datamatrix.encoder.HighLevelEncoder;
import com.google.zxing.datamatrix.encoder.SymbolShapeHint;
import com.google.zxing.oned.Code128Writer;
import com.google.zxing.qrcode.QRCodeWriter;
import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * @author satorux@google.com (Satoru Takabayashi) - creator
 * @author dswitkin@google.com (Daniel Switkin) - ported and expanded from C++
 */
public final class DataMatrixWriterTestCase extends Assert {

  @Test
  public void testDataMatrixImageWriter() {

    Map<EncodeHintType,Object> hints = new EnumMap<>(EncodeHintType.class);
    hints.put(EncodeHintType.DATA_MATRIX_SHAPE, SymbolShapeHint.FORCE_SQUARE);

    int bigEnough = 64;
    DataMatrixWriter writer = new DataMatrixWriter();
    BitMatrix matrix = writer.encode("Hello Google", BarcodeFormat.DATA_MATRIX, bigEnough, bigEnough, hints);
    assertNotNull(matrix);
    assertTrue(bigEnough >= matrix.getWidth());
    assertTrue(bigEnough >= matrix.getHeight());
  }

  @Test
  public void testDataMatrixWriter() {

    Map<EncodeHintType,Object> hints = new EnumMap<>(EncodeHintType.class);
    hints.put(EncodeHintType.DATA_MATRIX_SHAPE, SymbolShapeHint.FORCE_SQUARE);

    int bigEnough = 14;
    DataMatrixWriter writer = new DataMatrixWriter();
    BitMatrix matrix = writer.encode("Hello Me", BarcodeFormat.DATA_MATRIX, bigEnough, bigEnough, hints);
    assertNotNull(matrix);
    assertEquals(bigEnough, matrix.getWidth());
    assertEquals(bigEnough, matrix.getHeight());
  }

  @Test
  public void testDataMatrixTooSmall() {
    // The DataMatrix will not fit in this size, so the matrix should come back bigger
    int tooSmall = 8;
    DataMatrixWriter writer = new DataMatrixWriter();
    BitMatrix matrix = writer.encode("http://www.google.com/", BarcodeFormat.DATA_MATRIX, tooSmall, tooSmall, null);
    assertNotNull(matrix);
    assertTrue(tooSmall < matrix.getWidth());
    assertTrue(tooSmall < matrix.getHeight());
  }

  @Test
  public void testGS1DataMatrixStandardAndCompactRoundTrip() throws Exception {
    String gs1Data = "010123456789012810LOT42\u001d17260101";
    Map<DecodeHintType,Object> gs1DecodeHints = Collections.singletonMap(DecodeHintType.ASSUME_GS1, Boolean.TRUE);

    for (boolean compact : new boolean[] {false, true}) {
      Map<EncodeHintType,Object> encodeHints = new EnumMap<>(EncodeHintType.class);
      encodeHints.put(EncodeHintType.GS1_FORMAT, Boolean.TRUE);
      if (compact) {
        encodeHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
      }
      BitMatrix matrix = new DataMatrixWriter().encode(gs1Data, BarcodeFormat.DATA_MATRIX, 0, 0, encodeHints);
      BinaryBitmap bitmap = toBitmap(matrix);

      Result withoutHint = new DataMatrixReader().decode(bitmap);
      assertEquals("\u001d" + gs1Data, withoutHint.getText());
      assertEquals("]d2", withoutHint.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));

      Result withHint = new DataMatrixReader().decode(bitmap, gs1DecodeHints);
      assertEquals("]d2" + gs1Data, withHint.getText());
      assertEquals("]d2", withHint.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));

      // Re-encoding the decoded "\u001d..." text with GS1_FORMAT must not duplicate the leading FNC1
      BitMatrix roundTripped = new DataMatrixWriter().encode(
          withoutHint.getText(), BarcodeFormat.DATA_MATRIX, 0, 0, encodeHints);
      Result roundTrippedResult = new DataMatrixReader().decode(toBitmap(roundTripped), gs1DecodeHints);
      assertEquals("]d2" + gs1Data, roundTrippedResult.getText());
      assertEquals("]d2", roundTrippedResult.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));
    }
  }

  @Test
  public void testGS1DataMatrixStandardModesAndForceC40() throws Exception {
    Map<DecodeHintType,Object> gs1DecodeHints = Collections.singletonMap(DecodeHintType.ASSUME_GS1, Boolean.TRUE);

    // Standard mode with Force C40, Text, and Base 256 transitions across GS
    String[] payloads = {
        "ABCDEFGH\u001dIJKLMNOPQR",
        "abcdefgh\u001dijklmnopqr",
        "\u00e4\u00f6\u00fc\u00e4\u00f6\u00fc\u001d\u00e4\u00f6\u00fc\u00e4\u00f6\u00fc",
        "ABCDEFGH\u009dIJKLMNOPQR",
        "\u001d"
    };
    for (boolean forceC40 : new boolean[] {false, true}) {
      for (String payload : payloads) {
        Map<EncodeHintType,Object> encodeHints = new EnumMap<>(EncodeHintType.class);
        encodeHints.put(EncodeHintType.GS1_FORMAT, Boolean.TRUE);
        if (forceC40) {
          encodeHints.put(EncodeHintType.FORCE_C40, Boolean.TRUE);
        }
        BitMatrix matrix = new DataMatrixWriter().encode(payload, BarcodeFormat.DATA_MATRIX, 0, 0, encodeHints);
        Result withHint = new DataMatrixReader().decode(toBitmap(matrix), gs1DecodeHints);
        String expectedBody = payload.startsWith("\u001d") ? payload.substring(1) : payload;
        assertEquals("]d2" + expectedBody, withHint.getText());
        assertEquals("]d2", withHint.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));
      }
    }

    // Verify HighLevelEncoder emits FNC1 codeword 232 (not literal ASCII 30 or Base256 0x1D)
    String encodedBase256 = HighLevelEncoder.encodeHighLevel(
        "\u00e4\u00f6\u00fc\u00e4\u00f6\u00fc\u001d\u00e4\u00f6\u00fc\u00e4\u00f6\u00fc",
        SymbolShapeHint.FORCE_NONE, null, null, false, true);
    assertEquals(232, encodedBase256.charAt(0));
    assertTrue("Expected internal FNC1 codeword 232 after Base 256 segment",
        encodedBase256.indexOf((char) 232, 1) > 0);
  }

  @Test
  public void testGS1DataMatrixWithMacroHeaders() throws Exception {
    Map<DecodeHintType,Object> gs1DecodeHints = Collections.singletonMap(DecodeHintType.ASSUME_GS1, Boolean.TRUE);
    String[] payloads = {
        "[)>\u001e05\u001d1234\u001e\u0004",
        "[)>\u001e05\u001d\u001d1234\u001e\u0004",
        "[)>\u001e06\u001d\u001d1234\u001e\u0004"
    };

    for (String payload : payloads) {
      String encoded = HighLevelEncoder.encodeHighLevel(
          payload, SymbolShapeHint.FORCE_NONE, null, null, false, true);
      assertEquals(232, encoded.charAt(0));
      assertNotEquals(236, encoded.charAt(1));
      assertNotEquals(237, encoded.charAt(1));

      for (boolean compact : new boolean[] {false, true}) {
        Map<EncodeHintType,Object> encodeHints = new EnumMap<>(EncodeHintType.class);
        encodeHints.put(EncodeHintType.GS1_FORMAT, Boolean.TRUE);
        if (compact) {
          encodeHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
        }
        BitMatrix matrix = new DataMatrixWriter().encode(payload, BarcodeFormat.DATA_MATRIX, 0, 0, encodeHints);
        Result result = new DataMatrixReader().decode(toBitmap(matrix), gs1DecodeHints);
        assertEquals("]d2" + payload, result.getText());
        assertEquals("]d2", result.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));
      }
    }
  }

  @Test
  public void testNonGS1DataMatrixWithLiteralGSNotMarkedAsGS1() throws Exception {
    String literalGsData = "\u001d0101234567890128\u001d17260101";
    Map<DecodeHintType,Object> gs1DecodeHints = Collections.singletonMap(DecodeHintType.ASSUME_GS1, Boolean.TRUE);

    for (boolean compact : new boolean[] {false, true}) {
      Map<EncodeHintType,Object> encodeHints = new EnumMap<>(EncodeHintType.class);
      if (compact) {
        encodeHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
      }
      BitMatrix matrix = new DataMatrixWriter().encode(literalGsData, BarcodeFormat.DATA_MATRIX, 0, 0, encodeHints);
      Result result = new DataMatrixReader().decode(toBitmap(matrix), gs1DecodeHints);
      assertEquals(literalGsData, result.getText());
      assertEquals("]d1", result.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));
    }
  }

  @Test
  public void testCrossFormatAssumeGS1Consistency() throws Exception {
    String gs1Payload = "010123456789012810LOT42\u001d17260101";
    Map<DecodeHintType,Object> gs1DecodeHints = Collections.singletonMap(DecodeHintType.ASSUME_GS1, Boolean.TRUE);
    MultiFormatReader reader = new MultiFormatReader();

    // GS1-128
    BitMatrix code128 = new Code128Writer().encode(
        "\u00f1010123456789012810LOT42\u00f117260101", BarcodeFormat.CODE_128, 0, 10);
    Result c128Result = reader.decode(toBitmap(code128), gs1DecodeHints);
    assertEquals("]C1" + gs1Payload, c128Result.getText());
    assertEquals("]C1", c128Result.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));

    // GS1 DataMatrix (standard and compact)
    Map<EncodeHintType,Object> dmHints = new EnumMap<>(EncodeHintType.class);
    dmHints.put(EncodeHintType.GS1_FORMAT, Boolean.TRUE);
    Result dmStd = reader.decode(
        toBitmap(new DataMatrixWriter().encode(gs1Payload, BarcodeFormat.DATA_MATRIX, 0, 0, dmHints)), gs1DecodeHints);
    assertEquals("]d2" + gs1Payload, dmStd.getText());
    assertEquals("]d2", dmStd.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));

    dmHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    Result dmCompact = reader.decode(
        toBitmap(new DataMatrixWriter().encode(gs1Payload, BarcodeFormat.DATA_MATRIX, 0, 0, dmHints)), gs1DecodeHints);
    assertEquals("]d2" + gs1Payload, dmCompact.getText());
    assertEquals("]d2", dmCompact.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));

    // GS1 QR Code (Alphanumeric with '%' as FNC1 separator, standard and compact)
    Map<EncodeHintType,Object> qrHints = new EnumMap<>(EncodeHintType.class);
    qrHints.put(EncodeHintType.GS1_FORMAT, Boolean.TRUE);
    String qrGs1Alnum = "010123456789012810LOT42%17260101";
    Result qrStd = reader.decode(
        toBitmap(new QRCodeWriter().encode(qrGs1Alnum, BarcodeFormat.QR_CODE, 0, 0, qrHints)), gs1DecodeHints);
    assertEquals("]Q3" + gs1Payload, qrStd.getText());
    assertEquals("]Q3", qrStd.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));

    qrHints.put(EncodeHintType.QR_COMPACT, Boolean.TRUE);
    Result qrCompact = reader.decode(
        toBitmap(new QRCodeWriter().encode(qrGs1Alnum, BarcodeFormat.QR_CODE, 0, 0, qrHints)), gs1DecodeHints);
    assertEquals("]Q3" + gs1Payload, qrCompact.getText());
    assertEquals("]Q3", qrCompact.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));
  }

  @Test
  public void testCompactRectangularRoundTrip() throws Exception {
    Map<EncodeHintType,Object> encodeHints = new EnumMap<>(EncodeHintType.class);
    encodeHints.put(EncodeHintType.DATA_MATRIX_SHAPE, SymbolShapeHint.FORCE_RECTANGLE);
    encodeHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    // Lengths 1 to 49 cover every rectangular symbol size, including the 22 codeword 16x36 symbol
    StringBuilder content = new StringBuilder();
    for (int length = 1; length <= 49; length++) {
      content.append((char) ('!' + (length * 7) % 14));
      BitMatrix matrix = new DataMatrixWriter().encode(content.toString(), BarcodeFormat.DATA_MATRIX, 0, 0,
          encodeHints);
      assertTrue(matrix.getWidth() > matrix.getHeight());
      Result result = new DataMatrixReader().decode(toBitmap(matrix));
      assertEquals(content.toString(), result.getText());
    }
  }

  @Test
  @SuppressWarnings("deprecation")
  public void testCompactWithMinAndMaxSize() throws Exception {
    Map<EncodeHintType,Object> encodeHints = new EnumMap<>(EncodeHintType.class);
    encodeHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    Dimension[] sizes = {
        new Dimension(16, 16), new Dimension(18, 18), new Dimension(20, 20), new Dimension(22, 22),
        new Dimension(32, 32), new Dimension(32, 8), new Dimension(26, 12), new Dimension(36, 12),
        new Dimension(36, 16), new Dimension(48, 16)
    };
    // ASCII, C40, Text, X12, EDIFACT and Base 256 data. How it ends depends on the capacity left in the symbol.
    String[] payloads = {"A1", "ABCDEFGHI", "abcdefghi", "A*B>C*D>E", "[@@]^^\\[[@@]", "\u00e4\u00f6\u00fc\u00e4"};
    for (Dimension size : sizes) {
      encodeHints.put(EncodeHintType.MIN_SIZE, size);
      encodeHints.put(EncodeHintType.MAX_SIZE, size);
      for (String payload : payloads) {
        BitMatrix matrix = new DataMatrixWriter().encode(payload, BarcodeFormat.DATA_MATRIX, 0, 0, encodeHints);
        assertEquals(size, new Dimension(matrix.getWidth(), matrix.getHeight()));
        assertEquals(payload, new DataMatrixReader().decode(toBitmap(matrix)).getText());
      }
    }
  }

  @Test
  @SuppressWarnings("deprecation")
  public void testCompactWithMaxSizeSkipsWiderSymbols() throws Exception {
    Map<EncodeHintType,Object> encodeHints = new EnumMap<>(EncodeHintType.class);
    encodeHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    encodeHints.put(EncodeHintType.MAX_SIZE, new Dimension(26, 26));
    // The smallest symbol for 9 or 10 codewords is 32x8, and for 31 or 32 codewords 36x16. Both are too wide here.
    StringBuilder content = new StringBuilder();
    for (int length = 1; length <= 44; length++) {
      content.append((char) ('!' + (length * 7) % 14));
      BitMatrix matrix = new DataMatrixWriter().encode(content.toString(), BarcodeFormat.DATA_MATRIX, 0, 0,
          encodeHints);
      assertTrue(matrix.getWidth() <= 26);
      assertEquals(content.toString(), new DataMatrixReader().decode(toBitmap(matrix)).getText());
    }
  }

  @Test
  @SuppressWarnings("deprecation")
  public void testCompactSizeHintsEdgeCases() throws Exception {
    DataMatrixWriter writer = new DataMatrixWriter();
    DataMatrixReader reader = new DataMatrixReader();

    // MIN_SIZE alone: pads up to MIN_SIZE and skips narrower symbols (e.g. 18x18) when growing beyond it
    Map<EncodeHintType,Object> minOnlyHints = new EnumMap<>(EncodeHintType.class);
    minOnlyHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    minOnlyHints.put(EncodeHintType.MIN_SIZE, new Dimension(26, 12));
    BitMatrix minMatrix = writer.encode("Hello", BarcodeFormat.DATA_MATRIX, 0, 0, minOnlyHints);
    assertEquals(new Dimension(26, 12), new Dimension(minMatrix.getWidth(), minMatrix.getHeight()));
    assertEquals("Hello", reader.decode(toBitmap(minMatrix)).getText());

    String longerPayload = "a1!b2@c3#d4$e5%f6^g7&h8*";
    BitMatrix grownMatrix = writer.encode(longerPayload, BarcodeFormat.DATA_MATRIX, 0, 0, minOnlyHints);
    assertEquals(new Dimension(36, 12), new Dimension(grownMatrix.getWidth(), grownMatrix.getHeight()));
    assertEquals(longerPayload, reader.decode(toBitmap(grownMatrix)).getText());

    // Exact-capacity C40+ASCII payload (8 codewords in 14x14 without unlatch) must unlatch when MIN_SIZE grows it
    Map<EncodeHintType,Object> c40BoundaryHints = new EnumMap<>(EncodeHintType.class);
    c40BoundaryHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    c40BoundaryHints.put(EncodeHintType.MIN_SIZE, new Dimension(16, 16));
    BitMatrix c40Matrix = writer.encode("ABCDEFGHIA", BarcodeFormat.DATA_MATRIX, 0, 0, c40BoundaryHints);
    assertEquals(new Dimension(16, 16), new Dimension(c40Matrix.getWidth(), c40Matrix.getHeight()));
    assertEquals("ABCDEFGHIA", reader.decode(toBitmap(c40Matrix)).getText());

    // DATA_MATRIX_SHAPE combined with MIN_SIZE (18x8 is rectangular, so FORCE_SQUARE must choose 18x18)
    Map<EncodeHintType,Object> shapeHints = new EnumMap<>(EncodeHintType.class);
    shapeHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    shapeHints.put(EncodeHintType.DATA_MATRIX_SHAPE, SymbolShapeHint.FORCE_SQUARE);
    shapeHints.put(EncodeHintType.MIN_SIZE, new Dimension(18, 8));
    BitMatrix squareMatrix = writer.encode("Hello", BarcodeFormat.DATA_MATRIX, 0, 0, shapeHints);
    assertEquals(new Dimension(18, 18), new Dimension(squareMatrix.getWidth(), squareMatrix.getHeight()));
    assertEquals("Hello", reader.decode(toBitmap(squareMatrix)).getText());

    // Unsatisfiable constraints should fail in symbol lookup (not codeword-count mismatch)
    Map<EncodeHintType,Object> tooSmallHints = new EnumMap<>(EncodeHintType.class);
    tooSmallHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    tooSmallHints.put(EncodeHintType.MAX_SIZE, new Dimension(12, 12));
    try {
      writer.encode("Hello World!", BarcodeFormat.DATA_MATRIX, 0, 0, tooSmallHints);
      fail("Expected IllegalArgumentException when message exceeds MAX_SIZE");
    } catch (IllegalArgumentException expected) {
      assertTrue(expected.getMessage().contains("Can't find a symbol arrangement"));
    }

    Map<EncodeHintType,Object> contradictoryHints = new EnumMap<>(EncodeHintType.class);
    contradictoryHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    contradictoryHints.put(EncodeHintType.MIN_SIZE, new Dimension(20, 20));
    contradictoryHints.put(EncodeHintType.MAX_SIZE, new Dimension(16, 16));
    try {
      writer.encode("Hello", BarcodeFormat.DATA_MATRIX, 0, 0, contradictoryHints);
      fail("Expected IllegalArgumentException when MIN_SIZE exceeds MAX_SIZE");
    } catch (IllegalArgumentException expected) {
      assertTrue(expected.getMessage().contains("Can't find a symbol arrangement"));
    }
  }

  @Test
  @SuppressWarnings("deprecation")
  public void testLargestSymbolRoundTrip() throws Exception {
    // The 144x144 symbol is the only size whose interleaved blocks have unequal
    // data lengths (eight blocks of 156 codewords and two of 155), and its error
    // correction layout is where ISO/IEC 16022:2024 and legacy encoders differ.
    // Regression test for #2207: symbols written here must decode back.
    String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    StringBuilder content = new StringBuilder();
    int seed = 0x9E3779B9;
    while (content.length() < 1450) {
      seed = seed * 1664525 + 1013904223;
      content.append(alphabet.charAt((seed >>> 16) & 63));
    }
    for (boolean compact : new boolean[] {false, true}) {
      Map<EncodeHintType,Object> encodeHints = new EnumMap<>(EncodeHintType.class);
      encodeHints.put(EncodeHintType.DATA_MATRIX_COMPACT, compact);
      encodeHints.put(EncodeHintType.MIN_SIZE, new Dimension(144, 144));
      BitMatrix matrix = new DataMatrixWriter().encode(content.toString(), BarcodeFormat.DATA_MATRIX, 0, 0,
          encodeHints);
      assertEquals(144, matrix.getWidth());
      assertEquals(144, matrix.getHeight());
      // Default detection (toBitmap adds a quiet zone) and pure-barcode decoding
      assertEquals(content.toString(), new DataMatrixReader().decode(toBitmap(matrix)).getText());
      Map<DecodeHintType,Object> decodeHints =
          Collections.singletonMap(DecodeHintType.PURE_BARCODE, Boolean.TRUE);
      assertEquals(content.toString(),
          new DataMatrixReader().decode(toBitmap(matrix), decodeHints).getText());
    }
  }

  @Test
  public void testForceC40ShortAndExtendedAsciiTailRoundTrip() throws Exception {
    Map<EncodeHintType,Object> encodeHints = Collections.singletonMap(EncodeHintType.FORCE_C40, Boolean.TRUE);
    Map<DecodeHintType,Object> pureHints = Collections.singletonMap(DecodeHintType.PURE_BARCODE, Boolean.TRUE);

    String[] payloads = {
        "A",
        "\u00E1",
        "AA!",
        "A\u00C1",
        "AA\u00C1",
        "AAAAAAA\u00C1",
        "AAAAAAAAAA\u00C1",
        "AAAAAAAAAAAAA\u00C1",
        "AAAAAAAAAAAAAAAAAAA\u00C1",
        "AAAAAAAAAAAAAAAAAAAAAA\u00C1",
        "AAAAAAAAAAAAAAAAAAAAAAAAAAAA\u00C1",
        "AAAAAAAA!",
        "AAAAAAAAa",
        "AAAAAAAA\u0001"
    };
    for (String payload : payloads) {
      BitMatrix matrix = new DataMatrixWriter().encode(payload, BarcodeFormat.DATA_MATRIX, 0, 0, encodeHints);
      assertEquals(payload, new DataMatrixReader().decode(toBitmap(matrix), pureHints).getText());
    }
  }

  @Test
  public void testEdifactExtendedAsciiTailRoundTrip() throws Exception {
    Map<DecodeHintType,Object> pureHints = Collections.singletonMap(DecodeHintType.PURE_BARCODE, Boolean.TRUE);
    String[] defaultPayloads = {
        "!\"#$%&'()*+,\u00E1",
        "!\"#$%&'()*+,\u00E1a",
        "!\"#$%&'()*+,\u00E1\u00E2",
        "!\"#$%&'()*+,a\u00E1",
        "!\"#$%&'()*+,12",
        "!\"#$%&'()*+,12a",
        "!\"#$%&'()*+,1234"
    };
    for (String payload : defaultPayloads) {
      BitMatrix matrix = new DataMatrixWriter().encode(payload, BarcodeFormat.DATA_MATRIX, 0, 0);
      assertEquals(payload, new DataMatrixReader().decode(toBitmap(matrix), pureHints).getText());
    }

    Map<EncodeHintType,Object> gs1Encode = Collections.singletonMap(EncodeHintType.GS1_FORMAT, Boolean.TRUE);
    Map<DecodeHintType,Object> gs1Decode = new EnumMap<>(DecodeHintType.class);
    gs1Decode.put(DecodeHintType.PURE_BARCODE, Boolean.TRUE);
    gs1Decode.put(DecodeHintType.ASSUME_GS1, Boolean.TRUE);
    String gs1Payload = "!\"#$%&'()*+,\u00E1";
    BitMatrix gs1Matrix = new DataMatrixWriter().encode(gs1Payload, BarcodeFormat.DATA_MATRIX, 0, 0, gs1Encode);
    assertEquals("]d2" + gs1Payload, new DataMatrixReader().decode(toBitmap(gs1Matrix), gs1Decode).getText());
  }

  @Test
  public void testX12SeparatorsWithOtherPunctuationRoundTrip() throws Exception {
    // These failed with "Illegal character" after latching to X12 or EDIFACT
    String[] payloads = {
        "N1*12*M-1*LOT 7\rPID*5",
        "N3*12*9/1*LOT 7\rMAN*",
        "N4*LOT 7'SN1*NEW YORK*NEW YORK*LOT 7*NEW YORK",
        "N1*1.5\rITD*AB.C**P.O*EA",
        "N1*A/B\rDTM*AB.C**9/1*B2"
    };
    for (String payload : payloads) {
      BitMatrix matrix = new DataMatrixWriter().encode(payload, BarcodeFormat.DATA_MATRIX, 0, 0);
      assertEquals(payload, new DataMatrixReader().decode(toBitmap(matrix)).getText());
    }
  }

  @Test
  public void testMaxInputLengthAcceptedAndOversizedRejected() throws Exception {
    DataMatrixWriter writer = new DataMatrixWriter();
    DataMatrixReader reader = new DataMatrixReader();
    Map<DecodeHintType,Object> pureHints = Collections.singletonMap(DecodeHintType.PURE_BARCODE, Boolean.TRUE);

    // 3123 chars: Macro 05 (9 chars -> 1 codeword) + 3114 digits (1557 codewords) = 1558 codewords (144x144)
    StringBuilder macro3123 = new StringBuilder(3123);
    macro3123.append("[)>\u001E05\u001D");
    for (int i = 0; i < 3114; i++) {
      macro3123.append('0');
    }
    macro3123.append("\u001E\u0004");
    assertEquals(3123, macro3123.length());

    for (boolean compact : new boolean[] {false, true}) {
      Map<EncodeHintType,Object> hints = Collections.singletonMap(EncodeHintType.DATA_MATRIX_COMPACT, compact);
      BitMatrix matrix = writer.encode(macro3123.toString(), BarcodeFormat.DATA_MATRIX, 0, 0, hints);
      assertEquals(144, matrix.getWidth());
      assertEquals(144, matrix.getHeight());
      assertEquals(macro3123.toString(), reader.decode(toBitmap(matrix), pureHints).getText());
    }

    // 3124 chars (and huge inputs) cannot fit in any Data Matrix symbol and must fail fast
    StringBuilder tooBig3124 = new StringBuilder(3124);
    tooBig3124.append("[)>\u001E05\u001D");
    for (int i = 0; i < 3115; i++) {
      tooBig3124.append('0');
    }
    tooBig3124.append("\u001E\u0004");

    StringBuilder huge = new StringBuilder(50000);
    for (int i = 0; i < 50000; i++) {
      huge.append((i & 1) == 0 ? 'A' : '\u03E8');
    }

    for (String payload : new String[] {tooBig3124.toString(), huge.toString()}) {
      for (boolean compact : new boolean[] {false, true}) {
        Map<EncodeHintType,Object> hints = Collections.singletonMap(EncodeHintType.DATA_MATRIX_COMPACT, compact);
        try {
          writer.encode(payload, BarcodeFormat.DATA_MATRIX, 0, 0, hints);
          fail("Expected IllegalArgumentException for length " + payload.length() + ", compact=" + compact);
        } catch (IllegalArgumentException expected) {
          // expected
        }
      }
      try {
        HighLevelEncoder.encodeHighLevel(payload);
        fail("Expected IllegalArgumentException from HighLevelEncoder for length " + payload.length());
      } catch (IllegalArgumentException expected) {
        // expected
      }
    }
  }

  @Test
  public void testPureBarcodeRejectsInvalidDimensions() {
    DataMatrixReader reader = new DataMatrixReader();
    Map<DecodeHintType,Object> pureHints = Collections.singletonMap(DecodeHintType.PURE_BARCODE, Boolean.TRUE);

    // 6x6 (below minimum 8) and 200x200 (above maximum 144) with 1px module size must fail with NotFoundException
    // before allocating a sampled BitMatrix (previously reached BitMatrixParser and threw FormatException).
    for (int dim : new int[] {6, 200}) {
      BitMatrix matrix = new BitMatrix(dim, dim);
      matrix.set(0, 0);
      matrix.set(dim - 1, dim - 1);
      LuminanceSource source = new PlanarYUVLuminanceSource(new byte[dim * dim], dim, dim, 0, 0, dim, dim, false);
      Binarizer fixedBinarizer = new Binarizer(source) {
        @Override
        public BitArray getBlackRow(int y, BitArray row) {
          throw new UnsupportedOperationException();
        }

        @Override
        public BitMatrix getBlackMatrix() {
          return matrix;
        }

        @Override
        public Binarizer createBinarizer(LuminanceSource s) {
          throw new UnsupportedOperationException();
        }
      };
      try {
        reader.decode(new BinaryBitmap(fixedBinarizer), pureHints);
        fail("Expected NotFoundException for pure barcode dimension " + dim);
      } catch (NotFoundException expected) {
        // expected
      } catch (Exception unexpected) {
        fail("Expected NotFoundException for dimension " + dim + ", got " + unexpected);
      }
    }
  }

  private static BinaryBitmap toBitmap(BitMatrix matrix) {
    int quietZone = 4;
    int scale = 4;
    int width = (matrix.getWidth() + 2 * quietZone) * scale;
    int height = (matrix.getHeight() + 2 * quietZone) * scale;
    byte[] pixels = new byte[width * height];
    Arrays.fill(pixels, (byte) 0xFF);
    for (int y = 0; y < matrix.getHeight(); y++) {
      for (int x = 0; x < matrix.getWidth(); x++) {
        if (matrix.get(x, y)) {
          for (int dy = 0; dy < scale; dy++) {
            int row = ((y + quietZone) * scale + dy) * width;
            for (int dx = 0; dx < scale; dx++) {
              pixels[row + (x + quietZone) * scale + dx] = 0;
            }
          }
        }
      }
    }
    LuminanceSource source = new PlanarYUVLuminanceSource(pixels, width, height, 0, 0, width, height, false);
    return new BinaryBitmap(new HybridBinarizer(source));
  }

}
