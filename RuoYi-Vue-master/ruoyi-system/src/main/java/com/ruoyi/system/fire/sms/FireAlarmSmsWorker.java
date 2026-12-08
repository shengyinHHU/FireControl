package com.ruoyi.system.fire.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** Dedicated threads: slow SMS connections cannot block device heartbeat or 119 polling. */
@Configuration
public class FireAlarmSmsWorker {
    private static final Logger log=LoggerFactory.getLogger(FireAlarmSmsWorker.class);
    private final FireAlarmSmsService service;
    public FireAlarmSmsWorker(FireAlarmSmsService service) { this.service=service; }
    @Bean(name="fireAlarmSmsScheduler")
    public ThreadPoolTaskScheduler scheduler() {
        var scheduler=new ThreadPoolTaskScheduler();scheduler.setPoolSize(3);
        scheduler.setThreadNamePrefix("fire-alarm-sms-");return scheduler;
    }
    @Scheduled(scheduler="fireAlarmSmsScheduler",fixedDelay=5000,initialDelay=1000)
    public void discover() { guarded(() -> { service.discover();service.recoverUncertain(); }); }
    @Scheduled(scheduler="fireAlarmSmsScheduler",fixedDelay=1000,initialDelay=2000)
    public void sendFirst() { guarded(service::sendNext); }
    @Scheduled(scheduler="fireAlarmSmsScheduler",fixedDelay=1000,initialDelay=2000)
    public void sendSecond() { guarded(service::sendNext); }
    private void guarded(Runnable action) {
        try { action.run(); }
        catch(RuntimeException ex) { log.error("火警自动短信任务未完成，请检查数据库迁移及队列状态 ({})",ex.getClass().getSimpleName()); }
    }
}
