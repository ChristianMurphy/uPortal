import { describe, expect, it, vi } from 'vite-plus/test';
import { createActor, fromPromise, waitFor } from 'xstate';
import { deferred } from '../test-support/deferred';
import { ApiClient } from './api-client';
import type { Messages } from './i18n';
import { messagesMachine, type MessagesInput } from './messages.machine';

const api = new ApiClient({ contextPath: '/uPortal' });

function start() {
    const loads: { locale: string; keys: readonly string[] }[] = [];
    const answers: ReturnType<typeof deferred<Messages>>[] = [];
    const actor = createActor(
        messagesMachine.provide({
            actors: {
                load: fromPromise<Messages, MessagesInput>(({ input }) => {
                    loads.push({ locale: input.locale, keys: input.keys });
                    const answer = deferred<Messages>();
                    answers.push(answer);
                    return answer.promise;
                }),
            },
        }),
    ).start();
    const use = (locale: string, keys: readonly string[] = ['a']) => {
        actor.send({ type: 'locale.used', api, locale, keys });
    };
    return { actor, answers, loads, use };
}

describe('messagesMachine', () => {
    it('loads nothing for a component without messages', () => {
        const { actor, loads, use } = start();
        use('fr', []);
        expect(actor.getSnapshot().value).toBe('idle');
        expect(loads).toEqual([]);
    });

    it('loads the messages of a locale once, with every plural form', async () => {
        const { actor, answers, loads, use } = start();
        use('fr', ['a.other']);
        use('fr', ['a.other']);
        expect(loads).toHaveLength(1);
        expect(loads[0]?.keys).toContain('a.many');
        answers[0]?.resolve({ 'a.other': 'x' });
        await waitFor(actor, (snapshot) => snapshot.matches('ready'));
        use('fr', ['a.other']);
        expect(loads).toHaveLength(1);
        expect(actor.getSnapshot().context.messages).toEqual({ 'a.other': 'x' });
    });

    it('keeps the messages until those of another locale are there', async () => {
        const { actor, answers, use } = start();
        use('fr');
        answers[0]?.resolve({ a: 'fr' });
        await waitFor(actor, (snapshot) => snapshot.matches('ready'));
        use('sv');
        expect(actor.getSnapshot().value).toBe('loading');
        expect(actor.getSnapshot().context.messages).toEqual({ a: 'fr' });
        answers[1]?.resolve({ a: 'sv' });
        await vi.waitFor(() => {
            expect(actor.getSnapshot().context.messages).toEqual({ a: 'sv' });
        });
    });

    it('ignores the answer for a locale that is no longer used', async () => {
        const { actor, answers, loads, use } = start();
        use('fr');
        use('sv');
        expect(loads.map((load) => load.locale)).toEqual(['fr', 'sv']);
        answers[1]?.resolve({ a: 'sv' });
        await waitFor(actor, (snapshot) => snapshot.matches('ready'));
        answers[0]?.resolve({ a: 'fr' });
        await Promise.resolve();
        expect(actor.getSnapshot().context.messages).toEqual({ a: 'sv' });
    });
});
