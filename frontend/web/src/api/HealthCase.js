import service from '@/axios'

export function createHealthCase(data) {
  return service.post('/healthCase/create', data)
}

export function getHealthCaseInfo(id) {
  return service.get('/healthCase/getInfo', { params: { id } })
}

export function getHealthCaseList() {
  return service.get('/healthCase/list')
}

export function startHealthCompletion(id) {
  return service.post('/healthCase/completion/start', null, { params: { id } })
}

export function submitHealthCompletionAnswer(caseId, answer) {
  return service.post('/healthCase/completion/answer', { caseId, answer })
}

export function assessHealthRisk(id) {
  return service.post('/healthCase/risk/assess', null, { params: { id } })
}

export function generateHealthDecision(id) {
  return service.post('/healthCase/decision/generate', null, { params: { id } })
}

export function appendHealthFollowUp(caseId, changeDescription) {
  return service.post('/healthCase/follow-up', { caseId, changeDescription })
}
