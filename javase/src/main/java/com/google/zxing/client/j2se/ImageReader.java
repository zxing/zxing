/*
 * Copyright 2013 ZXing authors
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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.util.Base64;

/**
 * Encapsulates reading URIs as images. Supported image formats depend on the JVM's
 * {@code javax.imageio} plugins (TIFF is built-in on Java 9+; on Java 8, add a third-party
 * ImageIO plugin to the runtime classpath if TIFF support is needed).
 *
 * @author Sean Owen
 */
public final class ImageReader {

  private static final String IMAGE_MIME_PREFIX = "image/";
  private static final String BASE64TOKEN = ";base64,";
  
  private ImageReader() {
  }

  public static BufferedImage readImage(URI uri) throws IOException {
    if ("data".equalsIgnoreCase(uri.getScheme())) {
      return readDataURIImage(uri);
    }
    URL url;
    try {
      url = uri.toURL();
    } catch (IllegalArgumentException iae) {
      throw new IOException("Resource not found: " + uri, iae);
    }
    BufferedImage result;
    try {
      result = ImageIO.read(url);
    } catch (RuntimeException re) {
      throw new IOException("Could not load " + uri, re);
    }
    if (result == null) {
      throw new IOException("Could not load " + uri);
    }
    return result;
  }

  public static BufferedImage readDataURIImage(URI uri) throws IOException {
    String uriString = uri.getSchemeSpecificPart();
    if (!uriString.regionMatches(true, 0, IMAGE_MIME_PREFIX, 0, IMAGE_MIME_PREFIX.length())) {
      throw new IOException("Unsupported data URI MIME type");
    }
    int comma = uriString.indexOf(',');
    int base64Start = comma + 1 - BASE64TOKEN.length();
    if (base64Start <= IMAGE_MIME_PREFIX.length() ||
        !uriString.regionMatches(true, base64Start, BASE64TOKEN, 0, BASE64TOKEN.length())) {
      throw new IOException("Unsupported data URI encoding");
    }
    String base64Data = uriString.substring(comma + 1);
    byte[] imageBytes;
    try {
      imageBytes = Base64.getDecoder().decode(base64Data);
    } catch (IllegalArgumentException iae) {
      throw new IOException("Invalid base64 data URI", iae);
    }
    BufferedImage result;
    try {
      result = ImageIO.read(new ByteArrayInputStream(imageBytes));
    } catch (RuntimeException re) {
      throw new IOException("Could not decode image from data URI", re);
    }
    if (result == null) {
      throw new IOException("Could not decode image from data URI");
    }
    return result;
  }

}
