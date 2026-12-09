package com.ruoyi.system.fire.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Commit signals immediately wake two independent SMS senders; no alarm-table scanning. */
@Component
public class FireAlarmSmsWorker implements DisposableBean {
    private static final Logger log=LoggerFactory.getLogger(FireAlarmSmsWorker.class);
    private final FireAlarmSmsService service;
    private final AtomicBoolean[] active={new AtomicBoolean(),new AtomicBoolean()};
    private final AtomicLong signals=new AtomicLong();
    private final ExecutorService executor=Executors.newFixedThreadPool(2,r->{
        Thread thread=new Thread(r,"fire-alarm-sms-send");thread.setDaemon(true);return thread;
    });
    public FireAlarmSmsWorker(FireAlarmSmsService service) { this.service=service; }
    @PostConstruct public void initialize() { service.initialize(); }
    @EventListener(FireAlarmSmsService.QueueReady.class)
    public void committed() { wake(); }
    @EventListener(ApplicationReadyEvent.class)
    public void startup() { recoverQueue(); }
    // Recovery inspects committed SMS jobs, never discovers alarms or resends unknown outcomes.
    @Scheduled(fixedDelay=60000,initialDelay=60000)
    public void recoverQueue() {
        try { service.recoverUncertain();wake(); }
        catch(RuntimeException ex) { log.error("火情短信队列恢复失败 ({})",ex.getClass().getSimpleName()); }
    }
    private void wake() {
        signals.incrementAndGet(); startIdleLanes();
    }
    private void startIdleLanes() {
        for(var lane:active) if(lane.compareAndSet(false,true)) {
            try { executor.execute(()->{
                long observed=signals.get();
                try { while(!Thread.currentThread().isInterrupted() && service.sendNext()) { } }
                catch(RuntimeException ex) { log.error("火情短信提交未完成，请核对队列 ({})",ex.getClass().getSimpleName()); }
                finally { lane.set(false); if(signals.get()!=observed) startIdleLanes(); }
            }); } catch(RejectedExecutionException stopped) { lane.set(false); }
        }
    }
    @Override public void destroy() { executor.shutdownNow(); }
}
