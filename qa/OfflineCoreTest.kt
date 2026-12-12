package com.retroos.launcher
import java.time.LocalDateTime
import java.time.YearMonth
private var passed=0
private var failed=0
private fun test(name:String, check:()->Boolean) { try { if(check()) { passed++; println("PASS | $name") } else { failed++; println("FAIL | $name") } } catch(e:Throwable) { failed++; println("FAIL | $name | ${e.message}") } }
private fun at(s:String)=LocalDateTime.parse(s)
fun main() {
    test("Schedule before start") { !OfflineCore.scheduled(at("2026-12-07T08:59"),540,1020,31) }
    test("Schedule inclusive start") { OfflineCore.scheduled(at("2026-12-07T09:00"),540,1020,31) }
    test("Schedule exclusive end") { !OfflineCore.scheduled(at("2026-12-07T17:00"),540,1020,31) }
    test("Weekend excluded") { !OfflineCore.scheduled(at("2026-12-12T12:00"),540,1020,31) }
    test("Overnight Friday to Saturday allowed") { OfflineCore.scheduled(at("2026-12-12T06:59"),1320,420,31) }
    test("Overnight Saturday to Sunday excluded") { !OfflineCore.scheduled(at("2026-12-13T06:59"),1320,420,31) }
    test("Overnight end excluded") { !OfflineCore.scheduled(at("2026-12-12T07:00"),1320,420,31) }
    test("Sunday to Monday wrap") { OfflineCore.scheduled(at("2026-12-07T00:15"),1320,420,64) }
    test("Equal endpoints rejected") { !OfflineCore.scheduled(at("2026-12-07T09:00"),540,540,127) }
    test("Invalid day mask rejected") { !OfflineCore.scheduled(at("2026-12-07T09:00"),540,1020,128) }
    test("Invalid minute rejected") { !OfflineCore.scheduled(at("2026-12-07T09:00"),-1,1020,127) }
    test("Inactive schedule allows all") { OfflineCore.scheduleMessage(false,true,false,true)==null }
    test("Active schedule allows allowlist") { OfflineCore.scheduleMessage(true,true,true,true)==null }
    test("Active allow-only blocks ordinary") { OfflineCore.scheduleMessage(true,true,false,false)!=null }
    test("Active distracting-only blocks marked") { OfflineCore.scheduleMessage(true,false,false,true)!=null }
    test("Active distracting-only permits ordinary") { OfflineCore.scheduleMessage(true,false,false,false)==null }
    test("Disabled shared limit") { !OfflineCore.sharedLimitReached(99,0) }
    test("Shared limit boundary") { OfflineCore.sharedLimitReached(5,5) && !OfflineCore.sharedLimitReached(4,5) }
    test("Usage totals nonnegative and saturate") { OfflineCore.sumMinutes(listOf(Long.MAX_VALUE,5,-1))==Long.MAX_VALUE && OfflineCore.sumMinutes(listOf(1,2,-3))==3L }
    test("Timer deadline") { OfflineCore.remaining(1000,999)==1L && OfflineCore.remaining(1000,1000)==0L }
    test("Stopwatch active and paused") { OfflineCore.stopwatch(100,1000,1500)==600L && OfflineCore.stopwatch(100,null,1500)==100L }
    test("Leap month calendar") { OfflineCore.monthDays(YearMonth.of(2028,2)).size==29 && OfflineCore.monthDays(YearMonth.of(2027,2)).size==28 }
    test("Calendar date ordering") { val days=OfflineCore.monthDays(YearMonth.of(2026,12)); days.first().dayOfMonth==1 && days.last().dayOfMonth==31 }
    test("Decimal amount exact") { OfflineCore.amountCents("12.34")==1234L && OfflineCore.amountCents("0.01")==1L }
    test("Reject zero, negative and fractions of cent") { listOf("0","-2","0.001").all { OfflineCore.amountCents(it)==null } }
    test("Reject oversize and invalid amount") { listOf("NaN","abc","1000000.01","1e99").all { OfflineCore.amountCents(it)==null } }
    test("Money formatting") { OfflineCore.money(1234)=="12.34" && OfflineCore.money(0)=="0.00" }
    test("Game horizontal winner") { OfflineCore.winner(listOf("X","X","X","O","O","","","",""))=="X" }
    test("Game diagonal winner") { OfflineCore.winner(listOf("O","X","X","","O","","","","O"))=="O" }
    test("Game no winner or invalid board") { OfflineCore.winner(List(9){""})==null && OfflineCore.winner(emptyList())==null }
    test("Parse valid times") { OfflineCore.parseClock("9:05")==545 && OfflineCore.parseClock("23:59")==1439 && OfflineCore.parseClock("00:00")==0 }
    test("Reject invalid times") { listOf("24:00","12:60","9:5","noon", "-1:00").all { OfflineCore.parseClock(it)==null } }
    test("Format midnight and evening") { OfflineCore.minuteLabel(0)=="00:00" && OfflineCore.minuteLabel(1320)=="22:00" }
    test("Idle clock refreshes on next minute") { OfflineCore.clockRefreshDelay(61_000L,0L)==59_000L }
    test("Minute boundary waits one minute") { OfflineCore.clockRefreshDelay(60_000L,0L)==60_000L }
    test("Focus refreshes every second") { OfflineCore.clockRefreshDelay(61_000L,20_000L)==1000L }
    test("Focus expires promptly") { OfflineCore.clockRefreshDelay(61_000L,125L)==125L }
    println("TOTAL | $passed pass | $failed fail | ${passed+failed} pure Kotlin tests")
    if(failed>0) kotlin.system.exitProcess(1)
}
