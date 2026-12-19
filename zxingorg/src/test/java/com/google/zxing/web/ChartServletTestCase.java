/*
 * Copyright 2020 ZXing authors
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

package com.google.zxing.web;

import org.junit.Assert;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Tests {@link ChartServlet}.
 */
public final class ChartServletTestCase extends Assert {

  @Test
  public void testChart() throws Exception {
    ChartServlet servlet = new ChartServlet();

    for (String contentType : new String[] { "png", "jpeg", "gif"}) {
      MockHttpServletRequest request = new MockHttpServletRequest();
      request.setRequestURI("image." + contentType);
      Map<String, String> params = new HashMap<>();
      params.put("chl", "foo");
      params.put("chs", "100x100");
      params.put("chld", "M");
      request.setParameters(params);

      MockHttpServletResponse response = new MockHttpServletResponse();

      servlet.doGet(request, response);

      assertEquals(HttpServletResponse.SC_OK, response.getStatus());
      assertEquals("image/" + contentType, response.getContentType());
      assertTrue(response.getContentAsByteArray().length > 0);
    }

    servlet.destroy();
  }

  @Test
  public void testMarginBounds() throws Exception {
    ChartServlet servlet = new ChartServlet();

    for (String margin : new String[] { "0", "4", "100" }) {
      MockHttpServletRequest request = new MockHttpServletRequest();
      request.setRequestURI("/w/chart.png");
      request.setParameter("chl", "foo");
      request.setParameter("chs", "100x100");
      request.setParameter("chld", "L|" + margin);
      MockHttpServletResponse response = new MockHttpServletResponse();
      servlet.doGet(request, response);
      assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    for (String margin : new String[] { "-1", "101", "50000" }) {
      MockHttpServletRequest request = new MockHttpServletRequest();
      request.setRequestURI("/w/chart.png");
      request.setParameter("chl", "foo");
      request.setParameter("chs", "100x100");
      request.setParameter("chld", "L|" + margin);
      MockHttpServletResponse response = new MockHttpServletResponse();
      servlet.doGet(request, response);
      assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    servlet.destroy();
  }

  @Test
  public void testPostRawUtf8FormAndBounds() throws Exception {
    ChartServlet servlet = new ChartServlet();
    try {
      // Raw POST without charset defaults to UTF-8
      MockHttpServletRequest rawPost = new MockHttpServletRequest("POST", "/w/chart.png");
      rawPost.setServletPath("/w/chart.png");
      rawPost.setParameter("chs", "100x100");
      rawPost.setContentType("text/plain");
      rawPost.setContent("caf\u00e9".getBytes(StandardCharsets.UTF_8));
      MockHttpServletResponse rawResp = new MockHttpServletResponse();
      servlet.doPost(rawPost, rawResp);
      assertEquals(HttpServletResponse.SC_OK, rawResp.getStatus());
      assertEquals("image/png", rawResp.getContentType());

      // Form-urlencoded POST reads chl parameter
      MockHttpServletRequest formPost = new MockHttpServletRequest("POST", "/w/chart.png");
      formPost.setServletPath("/w/chart.png");
      formPost.setContentType("application/x-www-form-urlencoded");
      formPost.setParameter("chs", "100x100");
      formPost.setParameter("chl", "hello");
      MockHttpServletResponse formResp = new MockHttpServletResponse();
      servlet.doPost(formPost, formResp);
      assertEquals(HttpServletResponse.SC_OK, formResp.getStatus());

      // Oversized raw POST rejected with 400
      MockHttpServletRequest bigPost = new MockHttpServletRequest("POST", "/w/chart.png");
      bigPost.setServletPath("/w/chart.png");
      bigPost.setParameter("chs", "100x100");
      bigPost.setContentType("text/plain");
      bigPost.setContent(new byte[8193]);
      MockHttpServletResponse bigResp = new MockHttpServletResponse();
      servlet.doPost(bigPost, bigResp);
      assertEquals(HttpServletResponse.SC_BAD_REQUEST, bigResp.getStatus());
    } finally {
      servlet.destroy();
    }
  }

  @Test
  public void testDotInContextPathAndMatrixParam() throws Exception {
    ChartServlet servlet = new ChartServlet();
    try {
      MockHttpServletRequest dotContext = new MockHttpServletRequest("GET", "/v1.0/w/chart");
      dotContext.setServletPath("/w/chart");
      dotContext.setParameter("chs", "100x100");
      dotContext.setParameter("chl", "foo");
      MockHttpServletResponse dotResp = new MockHttpServletResponse();
      servlet.doGet(dotContext, dotResp);
      assertEquals(HttpServletResponse.SC_OK, dotResp.getStatus());
      assertEquals("image/png", dotResp.getContentType());

      MockHttpServletRequest matrixReq = new MockHttpServletRequest("GET", "/w/chart.png;v=1");
      matrixReq.setParameter("chs", "100x100");
      matrixReq.setParameter("chl", "foo");
      MockHttpServletResponse matrixResp = new MockHttpServletResponse();
      servlet.doGet(matrixReq, matrixResp);
      assertEquals(HttpServletResponse.SC_OK, matrixResp.getStatus());
      assertEquals("image/png", matrixResp.getContentType());

      MockHttpServletRequest badExt = new MockHttpServletRequest("GET", "/w/chart.bmp");
      badExt.setServletPath("/w/chart.bmp");
      badExt.setParameter("chs", "100x100");
      badExt.setParameter("chl", "foo");
      MockHttpServletResponse badResp = new MockHttpServletResponse();
      servlet.doGet(badExt, badResp);
      assertEquals(HttpServletResponse.SC_BAD_REQUEST, badResp.getStatus());
    } finally {
      servlet.destroy();
    }
  }

}
