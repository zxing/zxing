/*
 * Copyright 2017 ZXing authors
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

package com.google.zxing.client.j2se;

import org.junit.Assert;
import org.junit.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Iterator;

/**
 * Tests {@link ImageReader}.
 */
public final class ImageReaderTestCase extends Assert {
  
  @Test
  public void testDataURI() throws Exception {
    String uri = 
        "data:image/gif;base64,R0lGODlhEAAQAMQAAORHHOVSKudfOulrSOp3WOyDZu6QdvCchPGolfO0o/XBs/fNwfjZ0frl3/zy7////w" +
        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACH5BAkAABAALAAAAAAQABAAAAVVICSOZGlCQAosJ6" +
        "mu7fiyZeKqNKToQGDsM8hBADgUXoGAiqhSvp5QAnQKGIgUhwFUYLCVDFCrKUE1lBavAViFIDlTImbKC5Gm2hB0SlBCBMQiB0UjIQA7";
    BufferedImage image = ImageReader.readImage(new URI(uri));
    assertEquals(16, image.getWidth());
    assertEquals(16, image.getHeight());
  }

  @Test
  public void testCaseInsensitiveDataURI() throws Exception {
    String uri =
        "DATA:IMAGE/GIF;BASE64,R0lGODlhEAAQAMQAAORHHOVSKudfOulrSOp3WOyDZu6QdvCchPGolfO0o/XBs/fNwfjZ0frl3/zy7////w" +
        "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAACH5BAkAABAALAAAAAAQABAAAAVVICSOZGlCQAosJ6" +
        "mu7fiyZeKqNKToQGDsM8hBADgUXoGAiqhSvp5QAnQKGIgUhwFUYLCVDFCrKUE1lBavAViFIDlTImbKC5Gm2hB0SlBCBMQiB0UjIQA7";
    BufferedImage image = ImageReader.readImage(new URI(uri));
    assertEquals(16, image.getWidth());
    assertEquals(16, image.getHeight());
  }

  @Test(expected = IOException.class)
  public void testInvalidBase64DataURI() throws Exception {
    ImageReader.readImage(new URI("data:image/png;base64,@@@notbase64@@@"));
  }

  @Test(expected = IOException.class)
  public void testInvalidImageBytesDataURI() throws Exception {
    ImageReader.readImage(new URI("data:image/png;base64,bm90IGFuIGltYWdl"));
  }

  @Test(expected = IOException.class)
  public void testMissingSemicolonBeforeBase64DataURI() throws Exception {
    ImageReader.readImage(new URI("data:image/x-base64,AAAA"));
  }

  @Test(expected = IOException.class)
  public void testRelativeURI() throws Exception {
    ImageReader.readImage(new URI("nonexistent.png"));
  }

  @Test
  public void testMalformedTiffThrowsIOException() throws Exception {
    // Minimal TIFF declaring 65536x65536 (exceeds Integer.MAX_VALUE pixels), which throws
    // IllegalArgumentException in JDK 9-17 ImageReader.getDestination and IIOException in JDK 21+
    ByteBuffer bb = ByteBuffer.allocate(8 + 2 + 7 * 12 + 4).order(ByteOrder.LITTLE_ENDIAN);
    bb.put((byte) 'I').put((byte) 'I').putShort((short) 42).putInt(8);
    bb.putShort((short) 7);
    int[][] tags = {
      {256, 4, 1, 65536},
      {257, 4, 1, 65536},
      {258, 3, 1, 8},
      {259, 3, 1, 1},
      {262, 3, 1, 1},
      {273, 4, 1, 0},
      {279, 4, 1, 1}
    };
    for (int[] tag : tags) {
      bb.putShort((short) tag[0]).putShort((short) tag[1]).putInt(tag[2]).putInt(tag[3]);
    }
    bb.putInt(0);
    byte[] tiffBytes = bb.array();

    URI dataUri = new URI("data:image/tiff;base64," + Base64.getEncoder().encodeToString(tiffBytes));
    assertThrows(IOException.class, () -> ImageReader.readImage(dataUri));

    Path tempFile = Files.createTempFile("malformed", ".tiff");
    try {
      Files.write(tempFile, tiffBytes);
      assertThrows(IOException.class, () -> ImageReader.readImage(tempFile.toUri()));
    } finally {
      Files.deleteIfExists(tempFile);
    }
  }

  @Test
  public void testMalformedRLE8BmpThrowsIOException() throws Exception {
    // Verify jai-imageio-core is not hijacking BMP decoding ahead of the JDK reader
    Iterator<javax.imageio.ImageReader> bmpReaders = ImageIO.getImageReadersByFormatName("bmp");
    assertTrue(bmpReaders.hasNext());
    assertFalse(bmpReaders.next().getClass().getName().startsWith("com.github.jaiimageio."));

    // Minimal truncated 58-byte RLE8 BMP declaring a larger compressed payload than present
    ByteBuffer bb = ByteBuffer.allocate(58).order(ByteOrder.LITTLE_ENDIAN);
    bb.put((byte) 'B').put((byte) 'M');
    bb.putInt(58).putInt(0).putInt(58);
    bb.putInt(40).putInt(2).putInt(2).putShort((short) 1).putShort((short) 8);
    bb.putInt(1).putInt(1024).putInt(0).putInt(0).putInt(1).putInt(0).putInt(0);
    URI dataUri = new URI("data:image/bmp;base64," + Base64.getEncoder().encodeToString(bb.array()));
    assertThrows(IOException.class, () -> ImageReader.readImage(dataUri));
  }

}
