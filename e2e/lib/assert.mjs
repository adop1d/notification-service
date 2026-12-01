export class AssertionError extends Error {
  constructor(message, { expected, observed } = {}) {
    super(message);
    this.name = 'AssertionError';
    this.expected = expected;
    this.observed = observed;
  }
}

export function log(line) {
  console.log(`[${new Date().toISOString()}] ${line}`);
}

export function assert(condition, message, detail) {
  if (!condition) throw new AssertionError(message, detail);
}

export function assertEqual(actual, expected, label) {
  if (actual !== expected) {
    throw new AssertionError(`${label}: expected ${JSON.stringify(expected)}, observed ${JSON.stringify(actual)}`, {
      expected,
      observed: actual,
    });
  }
}

export async function runScenario(name, results, fn) {
  const result = {
    name,
    status: 'passed',
    startedAt: new Date().toISOString(),
    finishedAt: null,
    observations: {},
    failure: null,
  };
  results.push(result);
  log(`start ${name}`);
  const started = Date.now();
  try {
    await fn(result.observations);
  } catch (error) {
    result.status = 'failed';
    result.failure = error.message;
    error.scenario = name;
    throw error;
  } finally {
    result.finishedAt = new Date().toISOString();
    log(`${result.status === 'passed' ? 'PASS' : 'FAIL'} ${name} (${Date.now() - started}ms)`);
  }
}
