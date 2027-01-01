import { describe, expect, it } from 'vitest';
import { isTestMode, tableIdOf, watchSeatOf } from './router';

describe('tableIdOf', () => {
  it('reads the table id of a table link', () => {
    expect(tableIdOf('/t/Xq3vT0bW9mKpL2sYc7dRfA')).toBe('Xq3vT0bW9mKpL2sYc7dRfA');
    expect(tableIdOf('/t/abc_-1/')).toBe('abc_-1');
  });

  it('is null for any other path', () => {
    expect(tableIdOf('/')).toBeNull();
    expect(tableIdOf('/t/')).toBeNull();
    expect(tableIdOf('/t/a/b')).toBeNull();
    expect(tableIdOf('/x/abc')).toBeNull();
  });
});

describe('test mode (entry 9)', () => {
  it('/?test asks for a test table, any other search does not', () => {
    expect(isTestMode('?test')).toBe(true);
    expect(isTestMode('?test=1&x=2')).toBe(true);
    expect(isTestMode('')).toBe(false);
    expect(isTestMode('?testing')).toBe(false);
  });

  it('?seat= names the seat a tab follows, if it is a seat', () => {
    expect(watchSeatOf('?seat=E')).toBe('E');
    expect(watchSeatOf('?seat=W&x=1')).toBe('W');
    expect(watchSeatOf('?seat=e')).toBeNull();
    expect(watchSeatOf('?seat=X')).toBeNull();
    expect(watchSeatOf('')).toBeNull();
  });
});
