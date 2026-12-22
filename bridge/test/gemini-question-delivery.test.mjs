import test from "node:test";
import assert from "node:assert/strict";
import {findActiveGeminiQuestion} from "../gemini-helpers.mjs";
const step = (i, status = "WAITING", trajectoryId = "t") => ({
  type:"CORTEX_STEP_TYPE_ASK_QUESTION", status:"CORTEX_STEP_STATUS_"+status,
  metadata:{sourceTrajectoryStepInfo:{trajectoryId, stepIndex:i}},
  askQuestion:{questions:[{question:"Which?",options:[{id:"a",text:"A"}]}]},
});
test("explicit question ID never resolves a different waiting card", () => {
  assert.equal(findActiveGeminiQuestion({},[step(4,"DONE"),step(5)],"askq:4"),null);
  assert.equal(findActiveGeminiQuestion({},[step(4),step(5)],"askq:4").stepIndex,4);
});
test("no mutation target on absent, invalid, or ambiguous question", () => {
  assert.equal(findActiveGeminiQuestion({},[step(4,"DONE")],""),null);
  assert.equal(findActiveGeminiQuestion({},[step(4),step(5)],""),null);
  assert.equal(findActiveGeminiQuestion({},[step(4),step(4,"WAITING","other")],"askq:4"),null);
  assert.equal(findActiveGeminiQuestion({},[step(4)],"bogus"),null);
});
test("same active question in both desktop snapshots is one match", () => {
  const q = step(4);
  assert.equal(findActiveGeminiQuestion({waitingSteps:[{step:q}]},[q],"askq:4").trajectoryId,"t");
});