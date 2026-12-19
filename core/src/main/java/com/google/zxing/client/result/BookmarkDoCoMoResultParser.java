/*
 * Copyright 2007 ZXing authors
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

import com.google.zxing.Result;

/**
 * @author Sean Owen
 */
public final class BookmarkDoCoMoResultParser extends AbstractDoCoMoResultParser {

  @Override
  public URIParsedResult parse(Result result) {
    String rawText = getMassagedText(result);
    if (!rawText.startsWith("MEBKM:")) {
      return null;
    }
    String title = matchSingleDoCoMoPrefixedField("TITLE:", rawText, true);
    String[] rawUri = matchDoCoMoPrefixedField("URL:", rawText);
    if (rawUri == null) {
      return null;
    }
    String uri = rawUri[0].trim();
    if (!URIResultParser.isBasicallyValidURI(uri)) {
      return null;
    }
    URIParsedResult parsed = new URIParsedResult(uri, title);
    if (URIResultParser.isPossiblyMaliciousURI(uri) || URIResultParser.isPossiblyMaliciousURI(parsed.getURI())) {
      return null;
    }
    return parsed;
  }

}
