/*
 * Copyright 2016 ZXing authors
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

package com.google.zxing.multi;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.BufferedImageLuminanceSource;
import com.google.zxing.ChecksumException;
import com.google.zxing.DecodeHintType;
import com.google.zxing.FormatException;
import com.google.zxing.GrayscaleLuminanceSource;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.Reader;
import com.google.zxing.Result;
import com.google.zxing.ResultPoint;
import com.google.zxing.common.AbstractBlackBoxTestCase;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.Assert;
import org.junit.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests {@link MultipleBarcodeReader} and {@link ByQuadrantReader}.
 */
public final class MultiTestCase extends Assert {

  @Test
  public void testMulti() throws Exception {
    // Very basic test for now
    Path testBase = AbstractBlackBoxTestCase.buildTestBase("src/test/resources/blackbox/multi-1");

    Path testImage = testBase.resolve("1.png");
    BufferedImage image = ImageIO.read(testImage.toFile());
    LuminanceSource source = new BufferedImageLuminanceSource(image);
    BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));

    MultipleBarcodeReader reader = new GenericMultipleBarcodeReader(new MultiFormatReader());
    Result[] results = reader.decodeMultiple(bitmap);
    assertNotNull(results);
    assertEquals(2, results.length);

    assertEquals("031415926531", results[0].getText());
    assertEquals(BarcodeFormat.UPC_A, results[0].getBarcodeFormat());

    assertEquals("www.airtable.com/jobs", results[1].getText());
    assertEquals(BarcodeFormat.QR_CODE, results[1].getBarcodeFormat());
  }

  @Test
  public void testByQuadrantReaderContinuesAfterChecksumAndFormatExceptions() throws Exception {
    AtomicInteger calls = new AtomicInteger();
    Reader delegate = stubReader(image -> {
      int call = calls.getAndIncrement();
      if (call == 0) {
        throw ChecksumException.getChecksumInstance();
      }
      if (call == 1) {
        throw FormatException.getFormatInstance();
      }
      return new Result("ok", null, new ResultPoint[] {new ResultPoint(2.0f, 3.0f)}, BarcodeFormat.QR_CODE);
    });

    BinaryBitmap bitmap = new BinaryBitmap(
        new GlobalHistogramBinarizer(new GrayscaleLuminanceSource(20, 20, new byte[400])));
    Result result = new ByQuadrantReader(delegate).decode(bitmap);
    assertEquals("ok", result.getText());
    // Third attempt is bottom-left quadrant (xOffset = 0, yOffset = 10)
    assertEquals(2.0f, result.getResultPoints()[0].getX(), 0.0f);
    assertEquals(13.0f, result.getResultPoints()[0].getY(), 0.0f);
  }

  @Test
  public void testByQuadrantReaderOnePixelImageThrowsNotFound() {
    ByQuadrantReader reader = new ByQuadrantReader(new QRCodeReader());
    BinaryBitmap oneByOne = new BinaryBitmap(
        new GlobalHistogramBinarizer(new GrayscaleLuminanceSource(1, 1, new byte[1])));
    BinaryBitmap tenByOne = new BinaryBitmap(
        new GlobalHistogramBinarizer(new GrayscaleLuminanceSource(10, 1, new byte[10])));
    assertThrows(NotFoundException.class, () -> reader.decode(oneByOne));
    assertThrows(NotFoundException.class, () -> reader.decode(tenByOne));
  }

  @Test
  public void testGenericMultipleBarcodeReaderAdvancesPastRowZero() throws Exception {
    AtomicInteger fullImageCalls = new AtomicInteger();
    Reader delegate = stubReader(image -> {
      if (image.getWidth() == 300 && image.getHeight() == 300) {
        fullImageCalls.incrementAndGet();
        return new Result("top", null,
            new ResultPoint[] {new ResultPoint(10.0f, 0.0f), new ResultPoint(250.0f, 0.0f)},
            BarcodeFormat.CODE_128);
      }
      if (image.getHeight() == 299) {
        return new Result("bottom", null,
            new ResultPoint[] {new ResultPoint(10.0f, 250.0f), new ResultPoint(250.0f, 250.0f)},
            BarcodeFormat.CODE_128);
      }
      throw NotFoundException.getNotFoundInstance();
    });

    BinaryBitmap bitmap = new BinaryBitmap(
        new GlobalHistogramBinarizer(new GrayscaleLuminanceSource(300, 300, new byte[300 * 300])));
    Result[] results = new GenericMultipleBarcodeReader(delegate).decodeMultiple(bitmap);
    assertEquals(1, fullImageCalls.get());
    assertEquals(2, results.length);
    assertEquals("top", results[0].getText());
    assertEquals("bottom", results[1].getText());
    assertEquals(251.0f, results[1].getResultPoints()[0].getY(), 0.0f);
  }

  @Test
  public void testGenericMultipleBarcodeReaderNonCroppableSource() throws Exception {
    LuminanceSource nonCroppable = new LuminanceSource(300, 300) {
      @Override
      public byte[] getRow(int y, byte[] row) {
        return new byte[300];
      }

      @Override
      public byte[] getMatrix() {
        return new byte[300 * 300];
      }
    };
    Reader delegate = stubReader(image -> new Result("single", null,
        new ResultPoint[] {new ResultPoint(10.0f, 10.0f), new ResultPoint(50.0f, 10.0f)},
        BarcodeFormat.CODE_128));

    BinaryBitmap bitmap = new BinaryBitmap(new GlobalHistogramBinarizer(nonCroppable));
    Result[] results = new GenericMultipleBarcodeReader(delegate).decodeMultiple(bitmap);
    assertEquals(1, results.length);
    assertEquals("single", results[0].getText());
  }

  @FunctionalInterface
  private interface DecodeFunction {
    Result decode(BinaryBitmap image) throws NotFoundException, ChecksumException, FormatException;
  }

  private static Reader stubReader(DecodeFunction decode) {
    return new Reader() {
      @Override
      public Result decode(BinaryBitmap image) throws NotFoundException, ChecksumException, FormatException {
        return decode.decode(image);
      }

      @Override
      public Result decode(BinaryBitmap image, Map<DecodeHintType,?> hints)
          throws NotFoundException, ChecksumException, FormatException {
        return decode.decode(image);
      }

      @Override
      public void reset() {
        // do nothing
      }
    };
  }

}
