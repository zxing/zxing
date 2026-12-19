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

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.WriteListener;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.annotation.WebInitParam;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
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
    HttpServletResponse servletResponse = (HttpServletResponse) response;
    GuardedResponse guardedResponse = new GuardedResponse(servletResponse);
    Future<?> future;
    try {
      future = executorService.submit(() -> {
        try {
          chain.doFilter(request, guardedResponse);
          return null;
        } catch (IOException | ServletException e) {
          throw new WrappedException(e);
        }
      });
    } catch (RejectedExecutionException ree) {
      if (!servletResponse.isCommitted()) {
        servletResponse.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        writePlainMessage(servletResponse, "Server busy");
      }
      return;
    }

    try {
      future.get(timeoutSec, TimeUnit.SECONDS);
    } catch (TimeoutException e) {
      guardedResponse.detach();
      future.cancel(true);
      if (!servletResponse.isCommitted()) {
        servletResponse.setStatus(HttpServletResponse.SC_REQUEST_TIMEOUT);
        writePlainMessage(servletResponse, "Request took too long");
      }
    } catch (InterruptedException e) {
      guardedResponse.detach();
      future.cancel(true);
      Thread.currentThread().interrupt();
      if (!servletResponse.isCommitted()) {
        servletResponse.setStatus(HttpServletResponse.SC_REQUEST_TIMEOUT);
        writePlainMessage(servletResponse, "Request took too long");
      }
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
      guardedResponse.detach();
    }
  }

  private static void writePlainMessage(HttpServletResponse response, String message) throws IOException {
    try {
      response.getWriter().write(message);
    } catch (IllegalStateException ise) {
      response.getOutputStream().write(message.getBytes(StandardCharsets.UTF_8));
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

  /**
   * Prevents a still-running worker thread from mutating or writing to a container-recycled
   * {@link HttpServletResponse} after timeout.
   */
  private static final class GuardedResponse extends HttpServletResponseWrapper {

    private final Object lock = new Object();
    private final HttpServletResponse delegate;
    private boolean active = true;

    private GuardedResponse(HttpServletResponse delegate) {
      super(delegate);
      this.delegate = delegate;
    }

    private void detach() {
      synchronized (lock) {
        active = false;
      }
    }

    @Override
    public boolean isCommitted() {
      synchronized (lock) {
        return !active || delegate.isCommitted();
      }
    }

    @Override
    public void addCookie(Cookie cookie) {
      synchronized (lock) {
        if (active) {
          delegate.addCookie(cookie);
        }
      }
    }

    @Override
    public void sendError(int sc, String msg) throws IOException {
      synchronized (lock) {
        if (active) {
          delegate.sendError(sc, msg);
        }
      }
    }

    @Override
    public void sendError(int sc) throws IOException {
      synchronized (lock) {
        if (active) {
          delegate.sendError(sc);
        }
      }
    }

    @Override
    public void sendRedirect(String location) throws IOException {
      synchronized (lock) {
        if (active) {
          delegate.sendRedirect(location);
        }
      }
    }

    @Override
    public void setDateHeader(String name, long date) {
      synchronized (lock) {
        if (active) {
          delegate.setDateHeader(name, date);
        }
      }
    }

    @Override
    public void addDateHeader(String name, long date) {
      synchronized (lock) {
        if (active) {
          delegate.addDateHeader(name, date);
        }
      }
    }

    @Override
    public void setHeader(String name, String value) {
      synchronized (lock) {
        if (active) {
          delegate.setHeader(name, value);
        }
      }
    }

    @Override
    public void addHeader(String name, String value) {
      synchronized (lock) {
        if (active) {
          delegate.addHeader(name, value);
        }
      }
    }

    @Override
    public void setIntHeader(String name, int value) {
      synchronized (lock) {
        if (active) {
          delegate.setIntHeader(name, value);
        }
      }
    }

    @Override
    public void addIntHeader(String name, int value) {
      synchronized (lock) {
        if (active) {
          delegate.addIntHeader(name, value);
        }
      }
    }

    @Override
    public void setStatus(int sc) {
      synchronized (lock) {
        if (active) {
          delegate.setStatus(sc);
        }
      }
    }

    @Override
    public void setCharacterEncoding(String charset) {
      synchronized (lock) {
        if (active) {
          delegate.setCharacterEncoding(charset);
        }
      }
    }

    @Override
    public void setContentLength(int len) {
      synchronized (lock) {
        if (active) {
          delegate.setContentLength(len);
        }
      }
    }

    @Override
    public void setContentLengthLong(long len) {
      synchronized (lock) {
        if (active) {
          delegate.setContentLengthLong(len);
        }
      }
    }

    @Override
    public void setContentType(String type) {
      synchronized (lock) {
        if (active) {
          delegate.setContentType(type);
        }
      }
    }

    @Override
    public void setBufferSize(int size) {
      synchronized (lock) {
        if (active) {
          delegate.setBufferSize(size);
        }
      }
    }

    @Override
    public void flushBuffer() throws IOException {
      synchronized (lock) {
        if (active) {
          delegate.flushBuffer();
        }
      }
    }

    @Override
    public void resetBuffer() {
      synchronized (lock) {
        if (active) {
          delegate.resetBuffer();
        }
      }
    }

    @Override
    public void reset() {
      synchronized (lock) {
        if (active) {
          delegate.reset();
        }
      }
    }

    @Override
    public void setLocale(Locale loc) {
      synchronized (lock) {
        if (active) {
          delegate.setLocale(loc);
        }
      }
    }

    @Override
    public ServletOutputStream getOutputStream() throws IOException {
      synchronized (lock) {
        if (!active) {
          return new NoOpServletOutputStream();
        }
        ServletOutputStream out = delegate.getOutputStream();
        return new ServletOutputStream() {
          @Override
          public boolean isReady() {
            synchronized (lock) {
              return active && out.isReady();
            }
          }

          @Override
          public void setWriteListener(WriteListener writeListener) {
            synchronized (lock) {
              if (active) {
                out.setWriteListener(writeListener);
              }
            }
          }

          @Override
          public void write(int b) throws IOException {
            synchronized (lock) {
              if (active) {
                out.write(b);
              }
            }
          }

          @Override
          public void write(byte[] b, int off, int len) throws IOException {
            synchronized (lock) {
              if (active) {
                out.write(b, off, len);
              }
            }
          }

          @Override
          public void flush() throws IOException {
            synchronized (lock) {
              if (active) {
                out.flush();
              }
            }
          }

          @Override
          public void close() throws IOException {
            synchronized (lock) {
              if (active) {
                out.close();
              }
            }
          }
        };
      }
    }

    @Override
    public PrintWriter getWriter() throws IOException {
      synchronized (lock) {
        if (!active) {
          return new PrintWriter(new NoOpWriter());
        }
        PrintWriter writer = delegate.getWriter();
        return new PrintWriter(new Writer() {
          @Override
          public void write(char[] cbuf, int off, int len) {
            synchronized (lock) {
              if (active) {
                writer.write(cbuf, off, len);
              }
            }
          }

          @Override
          public void flush() {
            synchronized (lock) {
              if (active) {
                writer.flush();
              }
            }
          }

          @Override
          public void close() {
            synchronized (lock) {
              if (active) {
                writer.close();
              }
            }
          }
        });
      }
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
