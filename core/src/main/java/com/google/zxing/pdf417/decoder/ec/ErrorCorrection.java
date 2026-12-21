/*
 * Copyright 2012 ZXing authors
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

package com.google.zxing.pdf417.decoder.ec;

import com.google.zxing.ChecksumException;

/**
 * <p>PDF417 error correction implementation.</p>
 *
 * <p>This <a href="http://en.wikipedia.org/wiki/Reed%E2%80%93Solomon_error_correction#Example">example</a>
 * is quite useful in understanding the algorithm.</p>
 *
 * @author Sean Owen
 * @see com.google.zxing.common.reedsolomon.ReedSolomonDecoder
 */
public final class ErrorCorrection {

  /**
   * Number of error-correction codewords reserved for error detection (misdecode protection),
   * matching PDF417's 2 error-detection codewords (ISO/IEC 15438): ensures EC level 0 (2 EC
   * codewords) performs error detection only and bounds false-correction probability to O(1 / 929^2)
   * whenever erasures are used or {@code numECCodewords < MIN_UNRESERVED_EC_CODEWORDS}.
   */
  private static final int MISDECODE_PROTECTION = 2;

  /**
   * Minimum EC codeword count (EC level 2) at which pure-error decoding (0 erasures) retains full
   * {@code numECCodewords / 2} capacity without a misdecode reserve, since {@code >= 4} unknown
   * errors already carry a {@code 1 / v!} combinatorial factor.
   */
  private static final int MIN_UNRESERVED_EC_CODEWORDS = 8;

  private final ModulusGF field;

  public ErrorCorrection() {
    this.field = ModulusGF.PDF417_GF;
  }

  /**
   * Decodes and corrects errors and known erasures in-place. Reserves {@value #MISDECODE_PROTECTION}
   * error-correction codewords for error detection (so {@code 2 * errors + erasures <= numECCodewords - 2})
   * whenever erasures are used or {@code numECCodewords < 8} (EC levels 0 and 1); pure-error decoding
   * at EC levels 2 and above retains full {@code numECCodewords / 2} error-correction capacity.
   *
   * @param received received codewords
   * @param numECCodewords number of those codewords used for EC
   * @param erasures location of erasures
   * @return number of errors
   * @throws ChecksumException if errors cannot be corrected, maybe because of too many errors
   */
  public int decode(int[] received,
                    int numECCodewords,
                    int[] erasures) throws ChecksumException {

    if (received.length >= field.getSize()) {
      // A codeword must be shorter than the field; otherwise erasure and error positions
      // alias modulo (field.getSize() - 1) or index past the exponent table in exp()/log().
      throw ChecksumException.getChecksumInstance();
    }
    if (numECCodewords < 0 || numECCodewords > received.length) {
      throw ChecksumException.getChecksumInstance();
    }
    for (int codeword : received) {
      if (codeword < 0 || codeword >= field.getSize()) {
        throw ChecksumException.getChecksumInstance();
      }
    }

    boolean hasErasures = erasures != null && erasures.length > 0;
    int maxCorrectionCapacity =
        (hasErasures || numECCodewords < MIN_UNRESERVED_EC_CODEWORDS)
            ? numECCodewords - MISDECODE_PROTECTION
            : numECCodewords;

    int[] S = null;
    int order = field.getSize() - 1;
    for (int i = numECCodewords; i > 0; i--) {
      int eval = field.evaluateByLog(received, i == order ? 0 : i);
      if (eval != 0) {
        if (S == null) {
          S = new int[numECCodewords];
        }
        S[numECCodewords - i] = eval;
      }
    }

    if (S == null) {
      if (hasErasures) {
        validateErasures(erasures, received.length, maxCorrectionCapacity);
      }
      return 0;
    }

    if (maxCorrectionCapacity <= 0) {
      throw ChecksumException.getChecksumInstance();
    }

    int numErasures = 0;
    ModulusPoly erasureLocator = field.getOne();
    if (hasErasures) {
      boolean[] seen = new boolean[received.length];
      for (int erasure : erasures) {
        if (erasure < 0 || erasure >= received.length) {
          throw ChecksumException.getChecksumInstance();
        }
        if (seen[erasure]) {
          continue;
        }
        seen[erasure] = true;
        numErasures++;
        if (numErasures > maxCorrectionCapacity) {
          throw ChecksumException.getChecksumInstance();
        }
        int b = field.exp(received.length - 1 - erasure);
        // Add (1 - bx) term
        ModulusPoly term = new ModulusPoly(field, new int[]{field.subtract(0, b), 1});
        erasureLocator = erasureLocator.multiply(term);
      }
    }

    ModulusPoly syndrome = new ModulusPoly(field, S);
    if (numErasures > 0) {
      syndrome = modXPower(syndrome.multiply(erasureLocator), numECCodewords);
    }

    ModulusPoly[] lambdaOmega = runEuclideanAlgorithm(
        field.buildMonomial(numECCodewords, 1), syndrome, numECCodewords, numErasures, maxCorrectionCapacity);
    ModulusPoly lambda = lambdaOmega[0];
    ModulusPoly omega = lambdaOmega[1];
    ModulusPoly sigma = numErasures > 0 ? lambda.multiply(erasureLocator) : lambda;
    if (omega.isZero() || omega.getDegree() >= sigma.getDegree()) {
      throw ChecksumException.getChecksumInstance();
    }

    int[] errorLocations = findErrorLocations(sigma);
    int[] errorPositions = new int[errorLocations.length];
    for (int i = 0; i < errorLocations.length; i++) {
      int position = received.length - 1 - field.log(errorLocations[i]);
      if (position < 0) {
        throw ChecksumException.getChecksumInstance();
      }
      errorPositions[i] = position;
    }
    int[] errorMagnitudes = findErrorMagnitudes(omega, sigma, errorLocations);

    int correctedCount = 0;
    for (int i = 0; i < errorPositions.length; i++) {
      if (errorMagnitudes[i] != 0) {
        received[errorPositions[i]] = field.subtract(received[errorPositions[i]], errorMagnitudes[i]);
        correctedCount++;
      }
    }
    return correctedCount;
  }

  private static void validateErasures(int[] erasures, int receivedLength, int maxCorrectionCapacity)
      throws ChecksumException {
    if (maxCorrectionCapacity <= 0) {
      throw ChecksumException.getChecksumInstance();
    }
    boolean[] seen = new boolean[receivedLength];
    int numErasures = 0;
    for (int erasure : erasures) {
      if (erasure < 0 || erasure >= receivedLength) {
        throw ChecksumException.getChecksumInstance();
      }
      if (seen[erasure]) {
        continue;
      }
      seen[erasure] = true;
      numErasures++;
      if (numErasures > maxCorrectionCapacity) {
        throw ChecksumException.getChecksumInstance();
      }
    }
  }

  private ModulusPoly modXPower(ModulusPoly poly, int power) {
    int[] coeffs = poly.getCoefficients();
    if (coeffs.length <= power) {
      return poly;
    }
    int[] truncated = new int[power];
    System.arraycopy(coeffs, coeffs.length - power, truncated, 0, power);
    return new ModulusPoly(field, truncated);
  }

  private ModulusPoly[] runEuclideanAlgorithm(ModulusPoly a,
                                              ModulusPoly b,
                                              int R,
                                              int numErasures,
                                              int maxCorrectionCapacity)
      throws ChecksumException {
    // a is x^R (degree R) and b is the (erasure-modified) syndrome polynomial (degree < R)
    if (a.getDegree() < b.getDegree()) {
      throw new IllegalArgumentException();
    }

    ModulusPoly rLast = a;
    ModulusPoly r = b;
    ModulusPoly tLast = field.getZero();
    ModulusPoly t = field.getOne();

    // Run Euclidean algorithm until deg(r) < (R + numErasures) / 2
    int stopThreshold = R + numErasures;
    while (!r.isZero() && 2 * r.getDegree() >= stopThreshold) {
      ModulusPoly rLastLast = rLast;
      ModulusPoly tLastLast = tLast;
      rLast = r;
      tLast = t;

      // Divide rLastLast by rLast, with quotient in q and remainder in r
      if (rLast.isZero()) {
        // Oops, Euclidean algorithm already terminated?
        throw ChecksumException.getChecksumInstance();
      }
      r = rLastLast;
      ModulusPoly q = field.getZero();
      int denominatorLeadingTerm = rLast.getCoefficient(rLast.getDegree());
      int dltInverse = field.inverse(denominatorLeadingTerm);
      while (r.getDegree() >= rLast.getDegree() && !r.isZero()) {
        int degreeDiff = r.getDegree() - rLast.getDegree();
        int scale = field.multiply(r.getCoefficient(r.getDegree()), dltInverse);
        q = q.add(field.buildMonomial(degreeDiff, scale));
        r = r.subtract(rLast.multiplyByMonomial(degreeDiff, scale));
      }

      t = tLastLast.subtract(q.multiply(tLast));
    }

    if (2 * t.getDegree() + numErasures > maxCorrectionCapacity) {
      throw ChecksumException.getChecksumInstance();
    }

    int sigmaTildeAtZero = t.getCoefficient(0);
    if (sigmaTildeAtZero == 0) {
      throw ChecksumException.getChecksumInstance();
    }

    int inverse = field.inverse(sigmaTildeAtZero);
    ModulusPoly lambda = t.multiply(inverse);
    ModulusPoly omega = r.multiply(inverse);
    return new ModulusPoly[]{lambda, omega};
  }

  private int[] findErrorLocations(ModulusPoly errorLocator) throws ChecksumException {
    // This is a direct application of Chien's search
    int numErrors = errorLocator.getDegree();
    int[] result = new int[numErrors];
    int e = 0;
    for (int i = 1; i < field.getSize() && e < numErrors; i++) {
      if (errorLocator.evaluateAt(i) == 0) {
        result[e] = field.inverse(i);
        e++;
      }
    }
    if (e != numErrors) {
      throw ChecksumException.getChecksumInstance();
    }
    return result;
  }

  private int[] findErrorMagnitudes(ModulusPoly errorEvaluator,
                                    ModulusPoly errorLocator,
                                    int[] errorLocations) {
    int errorLocatorDegree = errorLocator.getDegree();
    if (errorLocatorDegree < 1) {
      return new int[0];
    }
    int[] formalDerivativeCoefficients = new int[errorLocatorDegree];
    for (int i = 1; i <= errorLocatorDegree; i++) {
      formalDerivativeCoefficients[errorLocatorDegree - i] =
          field.multiply(i, errorLocator.getCoefficient(i));
    }
    ModulusPoly formalDerivative = new ModulusPoly(field, formalDerivativeCoefficients);

    // This is directly applying Forney's Formula
    int s = errorLocations.length;
    int[] result = new int[s];
    for (int i = 0; i < s; i++) {
      int xiInverse = field.inverse(errorLocations[i]);
      int numerator = field.subtract(0, errorEvaluator.evaluateAt(xiInverse));
      int denominator = field.inverse(formalDerivative.evaluateAt(xiInverse));
      result[i] = field.multiply(numerator, denominator);
    }
    return result;
  }
}
