package com.letscode.buddy

import com.letscode.buddy.core.AgentIntent
import com.letscode.buddy.core.AgentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AgentParserTest {
    private val zone = ZoneId.of("UTC")
    // Wednesday 16 Dec 2026, 14:00 UTC
    private val now = ZonedDateTime.of(2026, 12, 16, 14, 0, 0, 0, zone).toInstant().toEpochMilli()

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private fun parse(text: String): AgentIntent? = AgentParser.parse(text, now, zone)

    @Test
    fun relativeReminders() {
        assertEquals(
            AgentIntent.AddReminder("Drink water", now + 20 * 60_000L),
            parse("Remind me in 20 minutes to drink water"),
        )
        assertEquals(
            AgentIntent.AddReminder("Push my branch", now + 2 * 3_600_000L),
            parse("in 2 hours remind me to push my branch"),
        )
        assertEquals(
            AgentIntent.AddReminder("Stretch", now + 45 * 60_000L),
            parse("remind me to stretch in 45 min"),
        )
        assertEquals(
            AgentIntent.AddReminder("Eat", now + 90 * 60_000L),
            parse("Remind me in an hour and a half to eat"),
        )
        assertEquals(
            AgentIntent.AddReminder("Check logs", now + 135 * 60_000L),
            parse("remind me in 2 hrs 15 mins to check logs"),
        )
        assertEquals(
            AgentIntent.AddReminder("Stretch", now + 30 * 60_000L),
            parse("remind me 30 minutes from now to stretch"),
        )
        assertEquals(
            AgentIntent.AddReminder("Buddy check-in", now + 10 * 60_000L),
            parse("call me in 10 minutes"),
        )
    }

    @Test
    fun clockReminders() {
        assertEquals(
            AgentIntent.AddReminder("Wake up", at(2026, 12, 17, 7, 30)),
            parse("wake me up at 7:30 am"),
        )
        assertEquals(
            AgentIntent.AddReminder("Call mom", at(2026, 12, 16, 19, 0)),
            parse("set an alarm for 7 pm to call mom"),
        )
        assertEquals(
            AgentIntent.AddReminder("Submit", at(2026, 12, 16, 18, 0)),
            parse("remind me at 6pm to submit"),
        )
        // "at 9" at 14:00 → nearest upcoming of 9am/9pm is 9pm today.
        assertEquals(
            AgentIntent.AddReminder("Reminder", at(2026, 12, 16, 21, 0)),
            parse("remind me at 9"),
        )
        assertEquals(
            AgentIntent.AddReminder("The demo", at(2026, 12, 16, 16, 30)),
            parse("remind me at 16:30 about the demo"),
        )
        assertEquals(
            AgentIntent.AddReminder("Submit the video", at(2026, 12, 17, 8, 0)),
            parse("remind me tomorrow at 8am to submit the video"),
        )
        assertEquals(
            AgentIntent.AddReminder("Push", at(2026, 12, 17, 9, 0)),
            parse("remind me tomorrow to push"),
        )
        assertEquals(
            AgentIntent.AddReminder("Take meds", at(2026, 12, 17, 7, 0), repeatDaily = true),
            parse("remind me every day at 7am to take meds"),
        )
    }

    @Test
    fun reminderEdgeCases() {
        assertTrue(parse("remind me to stretch") is AgentIntent.Clarify)
        assertTrue(parse("call me back") is AgentIntent.Clarify)
        // Reminders with no title get a sensible default.
        assertEquals(
            AgentIntent.AddReminder("Reminder", now + 10 * 60_000L),
            parse("remind me in 10 minutes"),
        )
        // Trailing please is removed from the title.
        assertEquals(
            AgentIntent.AddReminder("Push code", now + 15 * 60_000L),
            parse("remind me in 15 minutes to push code please"),
        )
    }

    @Test
    fun hackathonAutopilot() {
        assertEquals(AgentIntent.AutoPlan, parse("Plan my hackathon"))
        assertEquals(AgentIntent.AutoPlan, parse("auto schedule my breaks and meals"))
        assertEquals(AgentIntent.AutoPlan, parse("set up my hackathon day"))
        assertEquals(AgentIntent.AutoPlan, parse("auto plan"))
        // Questions about the schedule stay Q&A.
        assertNull(parse("What is the hackathon schedule?"))
        assertNull(parse("How should I plan my hackathon?"))
    }

    @Test
    fun breaks() {
        assertEquals(AgentIntent.RecurringBreaks(90, 6), parse("plan breaks every 90 minutes"))
        assertEquals(AgentIntent.RecurringBreaks(60, 6), parse("break every hour"))
        assertEquals(AgentIntent.RecurringBreaks(45, 3), parse("take 3 breaks every 45 minutes"))
        assertEquals(AgentIntent.AddBreak(now + 30 * 60_000L), parse("break in 30 minutes"))
        assertEquals(AgentIntent.AddBreak(at(2026, 12, 16, 16, 0)), parse("schedule a break at 4pm"))
        assertEquals(AgentIntent.AddBreak(now + 20 * 60_000L), parse("remind me to take a break in 20 minutes"))
        assertEquals(AgentIntent.BreakTimer(10), parse("take a 10-minute break"))
        assertEquals(AgentIntent.BreakTimer(10), parse("I need a break"))
        assertNull(parse("What are the meal breaks?"))
    }

    @Test
    fun focusSessions() {
        assertEquals(AgentIntent.StartFocus(50, 10), parse("Start a 50-minute focus session"))
        assertEquals(AgentIntent.StartFocus(25, 5), parse("pomodoro"))
        assertEquals(AgentIntent.StartFocus(25, 5), parse("start a pomodoro"))
        assertEquals(AgentIntent.StartFocus(90, 15), parse("focus for 90 minutes with a 15 minute break"))
        assertEquals(AgentIntent.StartFocus(50, 10), parse("focus"))
        assertNull(parse("What is a pomodoro?"))
        assertNull(parse("I can't focus today"))
    }

    @Test
    fun tasks() {
        assertEquals(AgentIntent.AddTask("Record the demo video"), parse("add task: record the demo video"))
        assertEquals(AgentIntent.AddTask("Finish README"), parse("add finish README to my checklist"))
        assertEquals(AgentIntent.AddTask("Push final build"), parse("add a task to my checklist: push final build"))
        assertEquals(AgentIntent.AddTask("Buy chargers"), parse("todo: buy chargers"))
        assertEquals(AgentIntent.CompleteTask("record the demo video"), parse("mark record the demo video as done"))
        assertEquals(AgentIntent.CompleteTask("push final build"), parse("check off push final build"))
        assertEquals(AgentIntent.CompleteTask("demo video"), parse("done with demo video"))
        assertEquals(AgentIntent.ListTasks, parse("what's on my checklist?"))
        assertEquals(AgentIntent.ListTasks, parse("my tasks"))
        assertEquals(AgentIntent.ListTasks, parse("todo list"))
        assertEquals(AgentIntent.ListTasks, parse("what do I have to do"))
    }

    @Test
    fun scheduleAndStatus() {
        assertEquals(AgentIntent.ListSchedule, parse("what's next?"))
        assertEquals(AgentIntent.ListSchedule, parse("my schedule"))
        assertEquals(AgentIntent.ListSchedule, parse("show my reminders"))
        assertEquals(AgentIntent.ListSchedule, parse("upcoming calls"))
        assertEquals(AgentIntent.Status, parse("how long until the deadline?"))
        assertEquals(AgentIntent.Status, parse("time left"))
        assertEquals(AgentIntent.Status, parse("What is the submission deadline?"))
        assertEquals(AgentIntent.Status, parse("When is the deadline?"))
        assertEquals(AgentIntent.Status, parse("how many hours until kickoff"))
    }

    @Test
    fun cancelScopes() {
        assertEquals(AgentIntent.CancelReminders(AgentIntent.CancelScope.NEXT), parse("cancel my next reminder"))
        assertEquals(AgentIntent.CancelReminders(AgentIntent.CancelScope.NEXT), parse("delete my last alarm"))
        assertEquals(AgentIntent.CancelReminders(AgentIntent.CancelScope.ALL_REMINDERS), parse("cancel all my reminders"))
        assertEquals(AgentIntent.CancelReminders(AgentIntent.CancelScope.ALL_REMINDERS), parse("clear my schedule"))
        assertEquals(AgentIntent.CancelPlan, parse("cancel my hackathon plan"))
        assertEquals(AgentIntent.CancelPlan, parse("turn off autopilot"))
        assertEquals(AgentIntent.CancelReminders(AgentIntent.CancelScope.TIMERS), parse("cancel my focus session"))
        assertEquals(AgentIntent.CancelReminders(AgentIntent.CancelScope.TIMERS), parse("cancel my breaks"))
    }

    @Test
    fun coachWhatNow() {
        assertEquals(AgentIntent.WhatNow, parse("what should I do now?"))
        assertEquals(AgentIntent.WhatNow, parse("What should I do next?"))
        assertEquals(AgentIntent.WhatNow, parse("what now"))
        assertEquals(AgentIntent.WhatNow, parse("coach me"))
        assertEquals(AgentIntent.WhatNow, parse("what's my next step?"))
        assertEquals(AgentIntent.WhatNow, parse("next best action"))
        assertEquals(AgentIntent.WhatNow, parse("what do I focus on next?"))
        // Schedule list still wins for "what's next?".
        assertEquals(AgentIntent.ListSchedule, parse("what's next?"))
    }

    @Test
    fun helpAndNonCommands() {
        assertEquals(AgentIntent.Help, parse("help"))
        assertEquals(AgentIntent.Help, parse("What can you do?"))
        assertNull(parse("What are the judging criteria?"))
        assertNull(parse("How are projects judged?"))
        assertNull(parse("Who won the football world cup?"))
        assertNull(parse("Where is the quiet room?"))
        assertNull(parse(""))
        // A handbook question that merely mentions "break" is not a command.
        assertNull(parse("What breaks are allowed in the schedule?"))
        // "How long until lunch?" is a handbook question, not the deadline countdown.
        assertNull(parse("How long until lunch?"))
    }
}
