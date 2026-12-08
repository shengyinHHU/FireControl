export const workflowStateLabel = state => ({ intake: '接报研判', duty_review: '值班领导审核', team_review: '带队领导审阅', chief_sign: '主要领导审签', tracking: '持续跟踪', closure_review: '闭环审核', closed: '已闭环' }[state] || state || '接报研判')
export const workflowActionLabel = action => ({ submit: '提交研判', approve: '审核通过', reject: '退回补充', progress: '记录处置进展', request_close: '申请闭环', close: '批准闭环' }[action] || action)
