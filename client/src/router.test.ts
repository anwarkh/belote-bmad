import { describe, expect, it } from 'vitest';
import { tableIdOf } from './router';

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
