package arc.util;

import arc.*;
import arc.func.*;
import arc.struct.*;

import java.util.concurrent.*;

/**
 * Utilities for threaded programming.
 */
public class Threads{

    public static <T> ThreadLocal<T> local(Prov<T> prov){
        return new ThreadLocal<T>(){
            @Override
            protected T initialValue(){
                return prov.get();
            }
        };
    }

    public static <T> T await(TeavmFuture<T> future){
        try{
            return future.get();
        }catch(Exception ex){
            throw new ArcRuntimeException(ex);
        }
    }

    public static void awaitAll(Seq<? extends TeavmFuture<?>> futures){
        try{
            for(TeavmFuture<?> f : futures){
                f.get();
            }
        }catch(Exception ex){
            throw new ArcRuntimeException(ex);
        }
    }

    /** @return an executor with a fixed number of threads which do not expire */
    public static TeavmSimpleExecutor executor(@Nullable String name, int threads){
        // Web backend: java.util.concurrent.Executors/ThreadPoolExecutor/ExecutorService
        // are ALL entirely unimplemented in TeaVM's classlib (confirmed against
        // TeaVM's own published JCL compatibility report, and by a real build
        // error when a first attempt tried to implement ExecutorService itself).
        // TeavmSimpleExecutor is a plain (non-java.util.concurrent-implementing)
        // class built directly on Thread + wait/notify instead, which TeaVM's
        // docs confirm genuinely work. Return type changed from ExecutorService
        // to TeavmSimpleExecutor accordingly -- every call site that declared a
        // field as ExecutorService needs the same retyping (see the other
        // patches shipped alongside this one).
        return new TeavmSimpleExecutor(threads, name, true);
    }

    /** @return an executor with a fixed number of threads which do not expire */
    public static TeavmSimpleExecutor executor(int threads){
        return new TeavmSimpleExecutor(threads, null, true);
    }

    /** @see #executor(String, int) */
    public static TeavmSimpleExecutor executor(@Nullable String name){
        return executor(name, OS.cores);
    }

    /** @see #executor(String, int) */
    public static TeavmSimpleExecutor executor(){
        return executor(null);
    }

    /** @return an executor with no max thread count. threads expire after 1 minute of inactivity
     *  @param min the number of threads to keep alive at all times after they are first started */
    public static TeavmSimpleExecutor unboundedExecutor(@Nullable String name, int min){
        // Web backend: see executor()'s comment above -- same TeavmSimpleExecutor,
        // just with a small fixed size rather than true unbounded growth (a real
        // "unbounded" pool has little meaning on a single physical JS thread anyway).
        return new TeavmSimpleExecutor(Math.max(min, 4), name, true);
    }

    /** @see #unboundedExecutor(String, int) */
    public static TeavmSimpleExecutor unboundedExecutor(@Nullable String name){
        return unboundedExecutor(name, 0);
    }

    /** @see #unboundedExecutor(String, int) */
    public static TeavmSimpleExecutor unboundedExecutor(){
        return unboundedExecutor(null);
    }

    /** @return an executor with a max thread count. threads expire after 1 minute of inactivity
     *  @param max maximum number of threads to create */
    public static TeavmSimpleExecutor boundedExecutor(@Nullable String name, int max){
        // Web backend: see executor()'s comment above.
        return new TeavmSimpleExecutor(max, name, true);
    }

    /** Shuts down the executor and waits for its termination indefinitely. */
    public static void await(TeavmSimpleExecutor exec){
        try{
            exec.shutdown();
            exec.awaitTermination(Long.MAX_VALUE, TimeUnit.SECONDS);
        }catch(InterruptedException e){
            throw new RuntimeException(e);
        }
    }

    public static void sleep(long ms){
        try{
            Thread.sleep(ms);
        }catch(InterruptedException e){
            throw new RuntimeException(e);
        }
    }

    public static void sleep(long ms, int ns){
        // TeaVM: Thread.sleep(long, int) doesn't exist in the classlib; the
        // browser timer granularity is milliseconds anyway.
        try{
            Thread.sleep(ms);
        }catch(InterruptedException e){
            throw new RuntimeException(e);
        }
    }

    /** Throws an exception in the main game thread.*/
    public static void throwAppException(Throwable t){
        Core.app.post(() -> {
            if(t instanceof RuntimeException){
                throw ((RuntimeException)t);
            }else{
                throw new RuntimeException(t);
            }
        });
    }

    /** Starts a new non-daemon thread.*/
    public static Thread thread(Runnable runnable){
        return thread(null, runnable);
    }

    /** Starts a new non-daemon thread.*/
    public static Thread thread(@Nullable String name, Runnable runnable){
        Thread thread = newThread(runnable, name, false);
        thread.start();
        return thread;
    }

    /** Starts a new daemon thread.*/
    public static Thread daemon(Runnable runnable){
        return daemon(null, runnable);
    }

    /** Starts a new daemon thread.*/
    public static Thread daemon(@Nullable String name, Runnable runnable){
        Thread thread = newThread(runnable, name, true);
        thread.start();
        return thread;
    }

    private static Thread newThread(Runnable r, @Nullable String name, boolean daemon){
        Thread thread = name == null ? new Thread(r) : new Thread(r, name);
        thread.setDaemon(daemon);
        thread.setUncaughtExceptionHandler((t, e) -> Log.err(e));
        return thread;
    }
}
