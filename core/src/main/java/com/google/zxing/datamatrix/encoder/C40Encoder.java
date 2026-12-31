/*
 * Copyright 2006-2007 Jeremias Maerki.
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

package com.google.zxing.datamatrix.encoder;

class C40Encoder implements Encoder {

  @Override
  public int getEncodingMode() {
    return HighLevelEncoder.C40_ENCODATION;
  }

  void encodeMaximal(EncoderContext context) {
    StringBuilder buffer = new StringBuilder();
    int lastCharSize = 0;
    int backtrackStartPosition = context.pos;
    int backtrackBufferLength = 0;
    while (context.hasMoreCharacters()) {
      char c = context.getCurrentChar();
      context.pos++;
      lastCharSize = encodeChar(context, c, buffer);
      if (buffer.length() % 3 == 0) {
        backtrackStartPosition = context.pos;
        backtrackBufferLength = buffer.length();
      }
    }
    if (backtrackBufferLength != buffer.length() &&
        shouldBacktrack(context, buffer.length(), lastCharSize, 1)) { // +1 for the latch to C40
      buffer.setLength(backtrackBufferLength);
      context.pos = backtrackStartPosition;
      context.resetSymbolInfo();
    }
    if (buffer.length() > 0) {
      context.writeCodeword(HighLevelEncoder.LATCH_TO_C40);
      handleEOD(context, buffer);
    } else {
      context.signalEncoderChange(HighLevelEncoder.ASCII_ENCODATION);
    }
  }

  @Override
  public void encode(EncoderContext context) {
    //step C
    StringBuilder buffer = new StringBuilder();
    int backtrackStartPosition = context.pos;
    int backtrackBufferLength = 0;
    while (context.hasMoreCharacters()) {
      char c = context.getCurrentChar();
      context.pos++;

      int lastCharSize = encodeChar(context, c, buffer);

      int count = buffer.length();
      if ((count % 3) == 0) {
        backtrackStartPosition = context.pos;
        backtrackBufferLength = count;
        if (!context.hasMoreCharacters()) {
          break;
        }
        int newMode = HighLevelEncoder.lookAheadTest(context.getMessage(), context.pos, getEncodingMode(),
            context.isGs1());
        if (newMode != getEncodingMode()) {
          // Return to ASCII encodation, which will actually handle latch to new mode
          context.signalEncoderChange(HighLevelEncoder.ASCII_ENCODATION);
          break;
        }
      } else if (!context.hasMoreCharacters()) {
        // Backtrack to the last triplet boundary unless ISO/IEC 16022 §5.2.5.2 allows keeping the partial tail
        // directly at end-of-symbol (without unlatching after a Shift 1 pad value).
        if (shouldBacktrack(context, count, lastCharSize, 0)) {
          buffer.setLength(backtrackBufferLength);
          context.pos = backtrackStartPosition;
          context.resetSymbolInfo();
        }
        break;
      }
    }
    handleEOD(context, buffer);
  }

  private static boolean shouldBacktrack(EncoderContext context,
                                         int bufferLength,
                                         int lastCharSize,
                                         int extraCodewords) {
    int unwritten = (bufferLength / 3) * 2;
    int curCodewordCount = context.getCodewordCount() + unwritten + extraCodewords;
    // Use non-failing lookup so an oversized partial tail can still backtrack and fit in a smaller symbol.
    SymbolInfo symbolInfo = context.lookupSymbolInfo(curCodewordCount);
    if (symbolInfo == null) {
      return true;
    }
    int available = symbolInfo.getDataCapacity() - curCodewordCount;
    int rest = bufferLength % 3;
    return (rest == 2 && available != 2) ||
        (rest == 1 && (lastCharSize > 1 || available != 1));
  }

  static void writeNextTriplet(EncoderContext context, StringBuilder buffer) {
    context.writeCodewords(encodeToCodewords(buffer));
    buffer.delete(0, 3);
  }

  /**
   * Handle "end of data" situations
   *
   * @param context the encoder context
   * @param buffer  the buffer with the remaining encoded characters
   */
  void handleEOD(EncoderContext context, StringBuilder buffer) {
    int unwritten = (buffer.length() / 3) * 2;
    int rest = buffer.length() % 3;

    int curCodewordCount = context.getCodewordCount() + unwritten;
    context.updateSymbolInfo(curCodewordCount);
    int available = context.getSymbolInfo().getDataCapacity() - curCodewordCount;

    if (rest == 2) {
      buffer.append('\0'); //Shift 1
      while (buffer.length() >= 3) {
        writeNextTriplet(context, buffer);
      }
      if (context.hasMoreCharacters()) {
        context.writeCodeword(HighLevelEncoder.C40_UNLATCH);
      }
    } else if (available == 1 && rest == 1) {
      while (buffer.length() >= 3) {
        writeNextTriplet(context, buffer);
      }
      if (context.hasMoreCharacters()) {
        context.writeCodeword(HighLevelEncoder.C40_UNLATCH);
      }
      // else no unlatch
      context.pos--;
    } else if (rest == 0) {
      while (buffer.length() >= 3) {
        writeNextTriplet(context, buffer);
      }
      if (available > 0 || context.hasMoreCharacters()) {
        context.writeCodeword(HighLevelEncoder.C40_UNLATCH);
      }
    } else {
      throw new IllegalStateException("Unexpected case. Please report!");
    }
    context.signalEncoderChange(HighLevelEncoder.ASCII_ENCODATION);
  }

  final int encodeChar(EncoderContext context, char c, StringBuilder sb) {
    if (context.isFnc1(c)) {
      sb.append('\1'); // Shift 2 Set
      sb.append('\u001b'); // FNC1 (27)
      return 2;
    }
    return encodeChar(c, sb);
  }

  int encodeChar(char c, StringBuilder sb) {
    if (c == ' ') {
      sb.append('\3');
      return 1;
    }
    if (c >= '0' && c <= '9') {
      sb.append((char) (c - 48 + 4));
      return 1;
    }
    if (c >= 'A' && c <= 'Z') {
      sb.append((char) (c - 65 + 14));
      return 1;
    }
    if (c < ' ') {
      sb.append('\0'); //Shift 1 Set
      sb.append(c);
      return 2;
    }
    if (c <= '/') {
      sb.append('\1'); //Shift 2 Set
      sb.append((char) (c - 33));
      return 2;
    }
    if (c <= '@') {
      sb.append('\1'); //Shift 2 Set
      sb.append((char) (c - 58 + 15));
      return 2;
    }
    if (c <= '_') {
      sb.append('\1'); //Shift 2 Set
      sb.append((char) (c - 91 + 22));
      return 2;
    }
    if (c <= 127) {
      sb.append('\2'); //Shift 3 Set
      sb.append((char) (c - 96));
      return 2;
    }
    sb.append("\1\u001e"); //Shift 2, Upper Shift
    int len = 2;
    len += encodeChar((char) (c - 128), sb);
    return len;
  }

  private static String encodeToCodewords(CharSequence sb) {
    int v = (1600 * sb.charAt(0)) + (40 * sb.charAt(1)) + sb.charAt(2) + 1;
    char cw1 = (char) (v / 256);
    char cw2 = (char) (v % 256);
    return new String(new char[] {cw1, cw2});
  }

}
