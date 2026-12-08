import test from 'node:test'
import assert from 'node:assert/strict'
import { isDisplayAlarm, isActiveFire } from '../../src/api/fire/rules.js'
test('shared closure removes device and 119 alarms, while review and tracking remain visible', () => {
  for (const sourceCode of ['119', 'device']) {
    const alarm = { id: '1', sourceCode, alarmType: 'FIRE', dataSource: 'database', status: '待核验' }
    for (const workflowState of ['intake', 'duty_review', 'team_review', 'chief_sign', 'tracking', 'closure_review']) assert.equal(isDisplayAlarm({ ...alarm, workflowState }), true)
    assert.equal(isDisplayAlarm({ ...alarm, workflowState: 'closed' }), false)
    assert.equal(isActiveFire({ ...alarm, workflowState: 'closed' }), false)
    assert.equal(isDisplayAlarm({ ...alarm, simulationHandledAt: '2026-12-07' }), false)
  }
})
