/*
 * Copyright 2022 ZXing authors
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

import com.google.common.net.MediaType;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ReadListener;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.WriteListener;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.annotation.WebInitParam;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpUpgradeHandler;
import jakarta.servlet.http.Part;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Reader;
import java.io.UnsupportedEncodingException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;

/**
 * Protect the decode endpoint from long-running requests.
 */
@WebFilter(urlPatterns = {"/w/decode"}, initParams = {
  @WebInitParam(name = "timeoutSec", value = "10"),
})
public final class TimeoutFilter implements Filter {

  private static final int DEFAULT_MAX_CONCURRENT =
      Math.max(4, Runtime.getRuntime().availableProcessors() * 2);

  private ExecutorService executorService;
  private int timeoutSec;

  @Override
  public void init(FilterConfig filterConfig) {
    String maxConcurrentParam = filterConfig.getInitParameter("maxConcurrent");
    int maxConcurrent = maxConcurrentParam == null
        ? DEFAULT_MAX_CONCURRENT
        : Integer.parseInt(maxConcurrentParam);
    ThreadPoolExecutor pool = new ThreadPoolExecutor(
        maxConcurrent, maxConcurrent, 60L, TimeUnit.SECONDS, new SynchronousQueue<>());
    pool.allowCoreThreadTimeOut(true);
    executorService = pool;
    timeoutSec = Integer.parseInt(filterConfig.getInitParameter("timeoutSec"));
  }

  @Override
  public void doFilter(ServletRequest request,
                       ServletResponse response,
                       FilterChain chain) throws IOException, ServletException {
    HttpServletRequest servletRequest = (HttpServletRequest) request;
    HttpServletResponse servletResponse = (HttpServletResponse) response;
    Guard guard = new Guard();
    GuardedRequest guardedRequest = new GuardedRequest(servletRequest, guard);
    GuardedResponse guardedResponse = new GuardedResponse(servletResponse, guard);
    Future<?> future;
    try {
      future = executorService.submit(() -> {
        try {
          chain.doFilter(guardedRequest, guardedResponse);
          return null;
        } catch (IOException | ServletException e) {
          throw new WrappedException(e);
        }
      });
    } catch (RejectedExecutionException ree) {
      writePlainMessage(servletResponse, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Server busy");
      return;
    }

    try {
      future.get(timeoutSec, TimeUnit.SECONDS);
    } catch (TimeoutException e) {
      guard.detach();
      future.cancel(true);
      writePlainMessage(servletResponse, HttpServletResponse.SC_REQUEST_TIMEOUT, "Request took too long");
    } catch (InterruptedException e) {
      guard.detach();
      future.cancel(true);
      Thread.currentThread().interrupt();
      writePlainMessage(servletResponse, HttpServletResponse.SC_REQUEST_TIMEOUT, "Request took too long");
    } catch (ExecutionException e) {
      Throwable cause = e.getCause();
      if (cause instanceof WrappedException) {
        cause = cause.getCause();
      }
      if (cause instanceof ServletException) {
        throw (ServletException) cause;
      }
      if (cause instanceof IOException) {
        throw (IOException) cause;
      }
      throw new ServletException(cause);
    } finally {
      guard.detach();
    }
  }

  private static void writePlainMessage(HttpServletResponse response,
                                        int status,
                                        String message) throws IOException {
    if (!response.isCommitted()) {
      response.resetBuffer();
      response.setStatus(status);
      response.setContentType(MediaType.PLAIN_TEXT_UTF_8.toString());
      response.setCharacterEncoding(StandardCharsets.UTF_8.name());
      try {
        response.getWriter().write(message);
      } catch (IllegalStateException ise) {
        response.getOutputStream().write(message.getBytes(StandardCharsets.UTF_8));
      }
    }
  }

  @Override
  public void destroy() {
    if (executorService != null) {
      executorService.shutdownNow();
      try {
        executorService.awaitTermination(5, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
  }

  private static final class WrappedException extends RuntimeException {
    private WrappedException(Throwable cause) {
      super(cause);
    }
  }

  private static final class Guard {
    private volatile boolean active = true;

    private boolean isActive() {
      return active;
    }

    private synchronized void detach() {
      active = false;
    }
  }

  private static final RequestDispatcher NO_OP_DISPATCHER = new RequestDispatcher() {
    @Override
    public void forward(ServletRequest request, ServletResponse response) {
      // no-op
    }

    @Override
    public void include(ServletRequest request, ServletResponse response) {
      // no-op
    }
  };

  /**
   * Prevents a still-running worker thread from reading or mutating a container-recycled
   * {@link HttpServletRequest} after timeout.
   */
  private static final class GuardedRequest extends HttpServletRequestWrapper {

    private final Guard guard;
    private final HttpServletRequest delegate;

    private GuardedRequest(HttpServletRequest delegate, Guard guard) {
      super(delegate);
      this.delegate = delegate;
      this.guard = guard;
    }

    @Override
    public Object getAttribute(String name) {
      synchronized (guard) {
        return guard.isActive() ? delegate.getAttribute(name) : null;
      }
    }

    @Override
    public Enumeration<String> getAttributeNames() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getAttributeNames() : Collections.emptyEnumeration();
      }
    }

    @Override
    public void setAttribute(String name, Object o) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setAttribute(name, o);
        }
      }
    }

    @Override
    public void removeAttribute(String name) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.removeAttribute(name);
        }
      }
    }

    @Override
    public String getCharacterEncoding() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getCharacterEncoding() : null;
      }
    }

    @Override
    public void setCharacterEncoding(String env) throws UnsupportedEncodingException {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setCharacterEncoding(env);
        }
      }
    }

    @Override
    public int getContentLength() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getContentLength() : -1;
      }
    }

    @Override
    public long getContentLengthLong() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getContentLengthLong() : -1L;
      }
    }

    @Override
    public String getContentType() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getContentType() : null;
      }
    }

    @Override
    public ServletInputStream getInputStream() throws IOException {
      synchronized (guard) {
        if (!guard.isActive()) {
          return new NoOpServletInputStream();
        }
        ServletInputStream in = delegate.getInputStream();
        return new ServletInputStream() {
          @Override
          public boolean isFinished() {
            return !guard.isActive() || in.isFinished();
          }

          @Override
          public boolean isReady() {
            return guard.isActive() && in.isReady();
          }

          @Override
          public void setReadListener(ReadListener readListener) {
            synchronized (guard) {
              if (guard.isActive()) {
                in.setReadListener(readListener);
              }
            }
          }

          @Override
          public int read() throws IOException {
            return guard.isActive() ? in.read() : -1;
          }

          @Override
          public int read(byte[] b, int off, int len) throws IOException {
            return guard.isActive() ? in.read(b, off, len) : -1;
          }

          @Override
          public void close() throws IOException {
            synchronized (guard) {
              if (guard.isActive()) {
                in.close();
              }
            }
          }
        };
      }
    }

    @Override
    public BufferedReader getReader() throws IOException {
      synchronized (guard) {
        if (!guard.isActive()) {
          return new BufferedReader(Reader.nullReader());
        }
        BufferedReader reader = delegate.getReader();
        return new BufferedReader(new Reader() {
          @Override
          public int read(char[] cbuf, int off, int len) throws IOException {
            return guard.isActive() ? reader.read(cbuf, off, len) : -1;
          }

          @Override
          public void close() throws IOException {
            synchronized (guard) {
              if (guard.isActive()) {
                reader.close();
              }
            }
          }
        });
      }
    }

    @Override
    public String getParameter(String name) {
      synchronized (guard) {
        return guard.isActive() ? delegate.getParameter(name) : null;
      }
    }

    @Override
    public Map<String, String[]> getParameterMap() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getParameterMap() : Collections.emptyMap();
      }
    }

    @Override
    public Enumeration<String> getParameterNames() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getParameterNames() : Collections.emptyEnumeration();
      }
    }

    @Override
    public String[] getParameterValues(String name) {
      synchronized (guard) {
        return guard.isActive() ? delegate.getParameterValues(name) : null;
      }
    }

    @Override
    public Locale getLocale() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getLocale() : Locale.getDefault();
      }
    }

    @Override
    public Enumeration<Locale> getLocales() {
      synchronized (guard) {
        return guard.isActive()
            ? delegate.getLocales()
            : Collections.enumeration(Collections.singletonList(Locale.getDefault()));
      }
    }

    @Override
    public RequestDispatcher getRequestDispatcher(String path) {
      synchronized (guard) {
        if (!guard.isActive()) {
          return NO_OP_DISPATCHER;
        }
        RequestDispatcher dispatcher = delegate.getRequestDispatcher(path);
        if (dispatcher == null) {
          return null;
        }
        return new RequestDispatcher() {
          @Override
          public void forward(ServletRequest request, ServletResponse response)
              throws ServletException, IOException {
            synchronized (guard) {
              if (guard.isActive()) {
                dispatcher.forward(request, response);
              }
            }
          }

          @Override
          public void include(ServletRequest request, ServletResponse response)
              throws ServletException, IOException {
            synchronized (guard) {
              if (guard.isActive()) {
                dispatcher.include(request, response);
              }
            }
          }
        };
      }
    }

    @Override
    public String getRemoteAddr() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getRemoteAddr() : null;
      }
    }

    @Override
    public String getRemoteHost() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getRemoteHost() : null;
      }
    }

    @Override
    public ServletContext getServletContext() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getServletContext() : null;
      }
    }

    @Override
    public AsyncContext startAsync() {
      synchronized (guard) {
        if (!guard.isActive()) {
          throw new IllegalStateException("Request timed out");
        }
        return delegate.startAsync();
      }
    }

    @Override
    public AsyncContext startAsync(ServletRequest servletRequest, ServletResponse servletResponse) {
      synchronized (guard) {
        if (!guard.isActive()) {
          throw new IllegalStateException("Request timed out");
        }
        return delegate.startAsync(servletRequest, servletResponse);
      }
    }

    @Override
    public boolean isAsyncStarted() {
      synchronized (guard) {
        return guard.isActive() && delegate.isAsyncStarted();
      }
    }

    @Override
    public boolean isAsyncSupported() {
      synchronized (guard) {
        return guard.isActive() && delegate.isAsyncSupported();
      }
    }

    @Override
    public AsyncContext getAsyncContext() {
      synchronized (guard) {
        if (!guard.isActive()) {
          throw new IllegalStateException("Request timed out");
        }
        return delegate.getAsyncContext();
      }
    }

    @Override
    public Cookie[] getCookies() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getCookies() : null;
      }
    }

    @Override
    public long getDateHeader(String name) {
      synchronized (guard) {
        return guard.isActive() ? delegate.getDateHeader(name) : -1L;
      }
    }

    @Override
    public String getHeader(String name) {
      synchronized (guard) {
        return guard.isActive() ? delegate.getHeader(name) : null;
      }
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
      synchronized (guard) {
        return guard.isActive() ? delegate.getHeaders(name) : Collections.emptyEnumeration();
      }
    }

    @Override
    public Enumeration<String> getHeaderNames() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getHeaderNames() : Collections.emptyEnumeration();
      }
    }

    @Override
    public int getIntHeader(String name) {
      synchronized (guard) {
        return guard.isActive() ? delegate.getIntHeader(name) : -1;
      }
    }

    @Override
    public String getMethod() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getMethod() : "";
      }
    }

    @Override
    public String getPathInfo() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getPathInfo() : null;
      }
    }

    @Override
    public String getPathTranslated() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getPathTranslated() : null;
      }
    }

    @Override
    public String getContextPath() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getContextPath() : "";
      }
    }

    @Override
    public String getQueryString() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getQueryString() : null;
      }
    }

    @Override
    public String getRequestURI() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getRequestURI() : null;
      }
    }

    @Override
    public StringBuffer getRequestURL() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getRequestURL() : new StringBuffer();
      }
    }

    @Override
    public String getServletPath() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getServletPath() : "";
      }
    }

    @Override
    public HttpSession getSession(boolean create) {
      synchronized (guard) {
        return guard.isActive() ? delegate.getSession(create) : null;
      }
    }

    @Override
    public HttpSession getSession() {
      synchronized (guard) {
        return guard.isActive() ? delegate.getSession() : null;
      }
    }

    @Override
    public String changeSessionId() {
      synchronized (guard) {
        if (!guard.isActive()) {
          throw new IllegalStateException("Request timed out");
        }
        return delegate.changeSessionId();
      }
    }

    @Override
    public boolean authenticate(HttpServletResponse response) throws IOException, ServletException {
      synchronized (guard) {
        return guard.isActive() && delegate.authenticate(response);
      }
    }

    @Override
    public void login(String username, String password) throws ServletException {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.login(username, password);
        }
      }
    }

    @Override
    public void logout() throws ServletException {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.logout();
        }
      }
    }

    @Override
    public Collection<Part> getParts() throws IOException, ServletException {
      if (!guard.isActive()) {
        return Collections.emptyList();
      }
      return delegate.getParts();
    }

    @Override
    public Part getPart(String name) throws IOException, ServletException {
      if (!guard.isActive()) {
        return null;
      }
      return delegate.getPart(name);
    }

    @Override
    public <T extends HttpUpgradeHandler> T upgrade(Class<T> handlerClass)
        throws IOException, ServletException {
      synchronized (guard) {
        if (!guard.isActive()) {
          throw new IllegalStateException("Request timed out");
        }
        return delegate.upgrade(handlerClass);
      }
    }
  }

  /**
   * Prevents a still-running worker thread from mutating or writing to a container-recycled
   * {@link HttpServletResponse} after timeout.
   */
  private static final class GuardedResponse extends HttpServletResponseWrapper {

    private final Guard guard;
    private final HttpServletResponse delegate;

    private GuardedResponse(HttpServletResponse delegate, Guard guard) {
      super(delegate);
      this.delegate = delegate;
      this.guard = guard;
    }

    @Override
    public boolean isCommitted() {
      synchronized (guard) {
        return !guard.isActive() || delegate.isCommitted();
      }
    }

    @Override
    public void addCookie(Cookie cookie) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.addCookie(cookie);
        }
      }
    }

    @Override
    public void sendError(int sc, String msg) throws IOException {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.sendError(sc, msg);
        }
      }
    }

    @Override
    public void sendError(int sc) throws IOException {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.sendError(sc);
        }
      }
    }

    @Override
    public void sendRedirect(String location) throws IOException {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.sendRedirect(location);
        }
      }
    }

    @Override
    public void setDateHeader(String name, long date) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setDateHeader(name, date);
        }
      }
    }

    @Override
    public void addDateHeader(String name, long date) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.addDateHeader(name, date);
        }
      }
    }

    @Override
    public void setHeader(String name, String value) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setHeader(name, value);
        }
      }
    }

    @Override
    public void addHeader(String name, String value) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.addHeader(name, value);
        }
      }
    }

    @Override
    public void setIntHeader(String name, int value) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setIntHeader(name, value);
        }
      }
    }

    @Override
    public void addIntHeader(String name, int value) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.addIntHeader(name, value);
        }
      }
    }

    @Override
    public void setStatus(int sc) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setStatus(sc);
        }
      }
    }

    @Override
    public void setCharacterEncoding(String charset) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setCharacterEncoding(charset);
        }
      }
    }

    @Override
    public void setContentLength(int len) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setContentLength(len);
        }
      }
    }

    @Override
    public void setContentLengthLong(long len) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setContentLengthLong(len);
        }
      }
    }

    @Override
    public void setContentType(String type) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setContentType(type);
        }
      }
    }

    @Override
    public void setBufferSize(int size) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setBufferSize(size);
        }
      }
    }

    @Override
    public void flushBuffer() throws IOException {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.flushBuffer();
        }
      }
    }

    @Override
    public void resetBuffer() {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.resetBuffer();
        }
      }
    }

    @Override
    public void reset() {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.reset();
        }
      }
    }

    @Override
    public void setLocale(Locale loc) {
      synchronized (guard) {
        if (guard.isActive()) {
          delegate.setLocale(loc);
        }
      }
    }

    @Override
    public ServletOutputStream getOutputStream() throws IOException {
      synchronized (guard) {
        if (!guard.isActive()) {
          return new NoOpServletOutputStream();
        }
        ServletOutputStream out = delegate.getOutputStream();
        return new ServletOutputStream() {
          @Override
          public boolean isReady() {
            synchronized (guard) {
              return guard.isActive() && out.isReady();
            }
          }

          @Override
          public void setWriteListener(WriteListener writeListener) {
            synchronized (guard) {
              if (guard.isActive()) {
                out.setWriteListener(writeListener);
              }
            }
          }

          @Override
          public void write(int b) throws IOException {
            synchronized (guard) {
              if (guard.isActive()) {
                out.write(b);
              }
            }
          }

          @Override
          public void write(byte[] b, int off, int len) throws IOException {
            synchronized (guard) {
              if (guard.isActive()) {
                out.write(b, off, len);
              }
            }
          }

          @Override
          public void flush() throws IOException {
            synchronized (guard) {
              if (guard.isActive()) {
                out.flush();
              }
            }
          }

          @Override
          public void close() throws IOException {
            synchronized (guard) {
              if (guard.isActive()) {
                out.close();
              }
            }
          }
        };
      }
    }

    @Override
    public PrintWriter getWriter() throws IOException {
      synchronized (guard) {
        if (!guard.isActive()) {
          return new PrintWriter(new NoOpWriter());
        }
        PrintWriter writer = delegate.getWriter();
        return new PrintWriter(new Writer() {
          @Override
          public void write(char[] cbuf, int off, int len) {
            synchronized (guard) {
              if (guard.isActive()) {
                writer.write(cbuf, off, len);
              }
            }
          }

          @Override
          public void flush() {
            synchronized (guard) {
              if (guard.isActive()) {
                writer.flush();
              }
            }
          }

          @Override
          public void close() {
            synchronized (guard) {
              if (guard.isActive()) {
                writer.close();
              }
            }
          }
        });
      }
    }
  }

  private static final class NoOpServletInputStream extends ServletInputStream {
    @Override
    public boolean isFinished() {
      return true;
    }

    @Override
    public boolean isReady() {
      return true;
    }

    @Override
    public void setReadListener(ReadListener readListener) {
      // no-op
    }

    @Override
    public int read() {
      return -1;
    }
  }

  private static final class NoOpServletOutputStream extends ServletOutputStream {
    @Override
    public boolean isReady() {
      return true;
    }

    @Override
    public void setWriteListener(WriteListener writeListener) {
      // no-op
    }

    @Override
    public void write(int b) {
      // no-op
    }
  }

  private static final class NoOpWriter extends Writer {
    @Override
    public void write(char[] cbuf, int off, int len) {
      // no-op
    }

    @Override
    public void flush() {
      // no-op
    }

    @Override
    public void close() {
      // no-op
    }
  }

}
