import { describe, expect, it } from 'vitest';
import { actionText, declarationButtonText, declarationMark, levelText } from './labels';

describe('levelText', () => {
  it('names a doubled or redoubled contract, nothing for a simple one', () => {
    expect(levelText('SIMPLE')).toBe('');
    expect(levelText('DOUBLED')).toBe('contré');
    expect(levelText('REDOUBLED')).toBe('surcontré');
  });
});

describe('declarationMark', () => {
  it('marks a seat that declared both as belote-rebelote', () => {
    const declarations = [
      { seat: 'S' as const, declaration: 'BELOTE' as const },
      { seat: 'S' as const, declaration: 'REBELOTE' as const },
    ];
    expect(declarationMark('S', declarations)).toBe('Belote-rebelote');
  });

  it('marks the one declaration of a seat, and nothing for a seat that declared none', () => {
    const declarations = [{ seat: 'E' as const, declaration: 'BELOTE' as const }];
    expect(declarationMark('E', declarations)).toBe('Belote');
    expect(declarationMark('W', declarations)).toBeUndefined();
    expect(declarationMark('E', [{ seat: 'E', declaration: 'REBELOTE' }])).toBe('Rebelote');
  });
});

describe('declarationButtonText', () => {
  it('names the declaration and the card', () => {
    expect(declarationButtonText('KH', 'BELOTE')).toBe('Belote — R♥');
    expect(declarationButtonText('QS', 'REBELOTE')).toBe('Rebelote — D♠');
  });
});

describe('actionText', () => {
  it('describes a double, a redouble and a declared card', () => {
    expect(actionText('E', { kind: 'double' })).toBe('Est contre');
    expect(actionText('S', { kind: 'redouble' })).toBe('Sud surcontre');
    expect(actionText('N', { kind: 'playCard', card: 'KH', declaration: 'BELOTE' })).toMatch(/ — belote$/);
    expect(actionText('N', { kind: 'playCard', card: 'KH' })).not.toMatch(/belote/);
  });
});
