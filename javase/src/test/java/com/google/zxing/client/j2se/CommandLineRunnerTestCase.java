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

package com.google.zxing.client.j2se;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Tests {@link CommandLineRunner}.
 */
public final class CommandLineRunnerTestCase extends Assert {

  @Test
  public void testCommandLineRunner() throws Exception {
    String[] args = { "--pure_barcode", "--try_harder",
      DecodeWorkerTestCase.IMAGE_DATA_URI, DecodeWorkerTestCase.IMAGE_NOBARCODE_DATA_URI };
    // Not a lot to do here but make sure it runs
    CommandLineRunner.main(args);
  }

  @Test
  public void testLocalPaths() throws Exception {
    Path targetDir = Files.createDirectories(Paths.get("target"));
    Path dir = Files.createTempDirectory(targetDir, "command line runner ");
    Path image = dir.resolve("barcode.png");
    try {
      MatrixToImageWriter.writeToPath(
          new QRCodeWriter().encode("local file", BarcodeFormat.QR_CODE, 100, 100), "png", image);
      String[] inputs = {
        image.toString(),
        image.toAbsolutePath().toString(),
        image.toAbsolutePath().toString().replace(File.separatorChar, '/'),
        image.toUri().toString(),
        dir.toString().replace(File.separatorChar, '/'),
        dir.toAbsolutePath().toString()
      };
      for (String input : inputs) {
        String output = runBrief(input);
        assertTrue(input + " -> " + output, output.contains(": Success"));
      }
    } finally {
      Files.deleteIfExists(image);
      Files.deleteIfExists(dir);
    }
  }

  @Test
  public void testRelativeDirectoryPath() throws Exception {
    Path targetDir = Files.createDirectories(Paths.get("target"));
    Path dir = Files.createTempDirectory(targetDir, "commandlinerunner");
    Path image = dir.resolve("barcode.png");
    try {
      MatrixToImageWriter.writeToPath(
          new QRCodeWriter().encode("local directory", BarcodeFormat.QR_CODE, 100, 100), "png", image);
      String output = runBrief(dir.toString().replace(File.separatorChar, '/'));
      assertTrue(output, output.contains(": Success"));
    } finally {
      Files.deleteIfExists(image);
      Files.deleteIfExists(dir);
    }
  }

  @Test
  public void testEmptyAndNonExistentInputs() {
    assertThrows(IOException.class, () -> runBrief(""));
    assertThrows(IOException.class, () -> runBrief("no-such-file.png"));
    assertThrows(IOException.class, () -> runBrief("#fragment"));
  }

  @Test
  public void testRecursiveCyclicSymlink() throws Exception {
    Path targetDir = Files.createDirectories(Paths.get("target"));
    Path dir = Files.createTempDirectory(targetDir, "commandlinerunner-symlink");
    Path subDir = Files.createDirectory(dir.resolve("sub"));
    Path image = dir.resolve("barcode.png");
    Path loop = subDir.resolve("loop");
    try {
      try {
        Files.createSymbolicLink(loop, dir.toAbsolutePath());
      } catch (UnsupportedOperationException | IOException e) {
        Assume.assumeNoException("Symbolic links not supported in this environment", e);
      }
      assertTrue(Files.isDirectory(loop));
      MatrixToImageWriter.writeToPath(
          new QRCodeWriter().encode("cyclic symlink", BarcodeFormat.QR_CODE, 100, 100), "png", image);
      String output = run("--brief", "--recursive", dir.toString());
      int first = output.indexOf(": Success");
      assertTrue(output, first >= 0);
      assertEquals(output, -1, output.indexOf(": Success", first + 1));
    } finally {
      Files.deleteIfExists(loop);
      Files.deleteIfExists(image);
      Files.deleteIfExists(subDir);
      Files.deleteIfExists(dir);
    }
  }

  private static String runBrief(String input) throws Exception {
    return run("--brief", input);
  }

  private static String run(String... args) throws Exception {
    PrintStream originalOut = System.out;
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8.name())) {
      System.setOut(out);
      CommandLineRunner.main(args);
    } finally {
      System.setOut(originalOut);
    }
    return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
  }

}
