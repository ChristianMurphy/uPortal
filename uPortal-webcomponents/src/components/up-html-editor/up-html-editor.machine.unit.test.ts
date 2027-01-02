import { describe, expect, it } from 'vite-plus/test';
import { createActor, fromCallback, fromPromise } from 'xstate';
import { deferred } from '../../test-support/deferred';
import type { LostPart } from './content-check';
import type * as SourceViewModule from './source-view';
import {
    htmlEditorMachine,
    type HtmlEditorEmitted,
    type HtmlEditorEvent,
    type SavedText,
    type SourceCommand,
    type SourceInput,
    type TextCommand,
    type ToolState,
} from './up-html-editor.machine';

const LOST: LostPart[] = [{ kind: 'element', name: 'iframe', count: 1 }];
const MODULE = { createSourceView: () => undefined } as unknown as typeof SourceViewModule;

function start() {
    const load = deferred<typeof SourceViewModule>();
    const actor = createActor(
        htmlEditorMachine.provide({
            actors: { loadSourceView: fromPromise(() => load.promise) },
        }),
    );
    actor.start();
    return { actor, load, value: () => actor.getSnapshot().value };
}

/** Lets a settled promise reach the machine. */
const settled = () => new Promise((resolve) => setTimeout(resolve));

describe('the HTML editor machine', () => {
    it.each(['link', 'image', 'caption'] as const)('opens and closes the %s dialog', (dialog) => {
        const { actor, value } = start();
        actor.send({ type: 'dialog.open', dialog });
        expect(value()).toMatchObject({ editing: { dialog } });
        actor.send({ type: 'dialog.close' });
        expect(value()).toMatchObject({ editing: 'writing' });
    });

    it('goes from a dialog to another one and to the HTML', () => {
        const { actor, value } = start();
        actor.send({ type: 'dialog.open', dialog: 'link' });
        actor.send({ type: 'dialog.open', dialog: 'image' });
        expect(value()).toMatchObject({ editing: { dialog: 'image' } });
        actor.send({ type: 'source.show' });
        expect(value()).toMatchObject({ editing: { source: 'loading' } });
        actor.send({ type: 'dialog.open', dialog: 'link' });
        actor.send({ type: 'source.show' });
        expect(value()).toMatchObject({ editing: { source: 'loading' } });
    });

    it('says why a dialog refuses its values, until it closes', () => {
        const { actor, value } = start();
        actor.send({ type: 'dialog.open', dialog: 'link' });
        actor.send({ type: 'dialog.refuse', refusal: 'link-address' });
        expect(value()).toMatchObject({ editing: { dialog: 'link' } });
        expect(actor.getSnapshot().context.refusal).toBe('link-address');
        actor.send({ type: 'dialog.close' });
        expect(actor.getSnapshot().context.refusal).toBeUndefined();
    });

    it('loads the HTML view', async () => {
        const { actor, load, value } = start();
        actor.send({ type: 'source.show' });
        load.resolve(MODULE);
        await settled();
        expect(value()).toMatchObject({ editing: { source: 'shown' } });
        expect(actor.getSnapshot().context.sourceView).toBe(MODULE);
        actor.send({ type: 'source.hide' });
        expect(value()).toMatchObject({ editing: 'writing' });
    });

    it('goes back when the HTML view does not load, until something else is done', async () => {
        const { actor, load, value } = start();
        actor.send({ type: 'source.show' });
        load.reject(new Error('offline'));
        await settled();
        expect(value()).toMatchObject({ editing: 'writing' });
        expect(actor.getSnapshot().context.sourceFailed).toBe(true);
        actor.send({ type: 'dialog.open', dialog: 'link' });
        expect(actor.getSnapshot().context.sourceFailed).toBe(false);
    });

    it('says nothing about a failure after the view was closed', async () => {
        const { actor, load, value } = start();
        actor.send({ type: 'source.show' });
        actor.send({ type: 'source.hide' });
        load.reject(new Error('offline'));
        await settled();
        expect(value()).toMatchObject({ editing: 'writing' });
        expect(actor.getSnapshot().context.sourceFailed).toBe(false);
    });

    it('shows a notice only when a save loses something', () => {
        const { actor, value } = start();
        actor.send({ type: 'content.checked', lost: [] });
        expect(value()).toMatchObject({ notice: 'none' });
        actor.send({ type: 'content.checked', lost: LOST });
        expect(value()).toMatchObject({ notice: 'short' });
        expect(actor.getSnapshot().context.lost).toBe(LOST);
        actor.send({ type: 'content.checked', lost: [] });
        expect(value()).toMatchObject({ notice: 'none' });
    });

    it('keeps an open list open while the source is typed', () => {
        const { actor, value } = start();
        actor.send({ type: 'content.checked', lost: LOST });
        actor.send({ type: 'notice.toggle' });
        const more: LostPart[] = [...LOST, { kind: 'element', name: 'div', count: 1 }];
        actor.send({ type: 'content.checked', lost: more });
        expect(value()).toMatchObject({ notice: 'list' });
        expect(actor.getSnapshot().context.lost).toBe(more);
        actor.send({ type: 'notice.toggle' });
        expect(value()).toMatchObject({ notice: 'short' });
        actor.send({ type: 'content.checked', lost: [] });
        expect(value()).toMatchObject({ notice: 'none' });
    });
});

const tool = (name: string): ToolState => ({
    name,
    message: name,
    argument: undefined,
    glyph: '',
    mirrored: false,
    pressed: undefined,
    enabled: true,
});

const SAVED: SavedText = { doc: 'doc', selection: 'here', target: undefined };

/** The machine with editors that write down their commands, and answer when a test says so. */
function withEditors() {
    const log: unknown[] = [];
    let say: ((event: HtmlEditorEvent) => void) | undefined;
    const machine = htmlEditorMachine.provide({
        actors: {
            loadSourceView: fromPromise(() => Promise.resolve(MODULE)),
            text: fromCallback<TextCommand, undefined, HtmlEditorEvent>(({ receive, sendBack }) => {
                say = sendBack;
                receive((command) => {
                    log.push(command);
                    if (command.type === 'save') {
                        sendBack({ type: 'text.saved', saved: SAVED });
                    }
                });
                sendBack({ type: 'text.started' });
            }),
            source: fromCallback<SourceCommand, SourceInput, HtmlEditorEvent>(
                ({ input, receive, sendBack }) => {
                    log.push({ source: 'starts', module: input.module === MODULE });
                    receive((command) => {
                        log.push({ source: command });
                    });
                    sendBack({ type: 'source.started' });
                },
            ),
        },
        actions: {
            write: (_, { html }) => {
                log.push({ write: html });
            },
        },
    });
    const run = (snapshot?: ReturnType<ReturnType<typeof createActor>['getPersistedSnapshot']>) => {
        const actor = createActor(machine, { snapshot });
        actor.on('*', (event: HtmlEditorEmitted) => log.push({ emitted: event }));
        actor.start();
        return actor;
    };
    return {
        run,
        say: (event: HtmlEditorEvent) => {
            say?.(event);
        },
        /** What happened since the last call. */
        log: () => log.splice(0),
    };
}

const focus = (target: string) => ({ emitted: { type: 'focus.requested', target } });
const open = (value: string, saved?: SavedText) => ({ type: 'open', value, saved });

describe('the HTML editor machine and its editors', () => {
    it('opens nothing before the element has read its text box', () => {
        const { run, log } = withEditors();
        const actor = run();
        expect(log()).toEqual([]);
        actor.send({ type: 'content.opened', value: '<p>a</p>', lost: LOST });
        expect(log()).toEqual([open('<p>a</p>')]);
        expect(actor.getSnapshot().value).toEqual({ editing: 'writing', notice: 'short' });
        expect(actor.getSnapshot().context.value).toBe('<p>a</p>');
    });

    it('writes a change into the text box before the page hears of it', () => {
        const { run, say, log } = withEditors();
        const actor = run();
        actor.send({ type: 'content.opened', value: 'a', lost: LOST });
        log();
        say({ type: 'content.changed', html: 'b' });
        // In the same tick, because the form may be sent right after
        expect(actor.getSnapshot().context.value).toBe('b');
        expect(log()).toEqual([
            { write: 'b' },
            { emitted: { type: 'content.changed', html: 'b' } },
        ]);
        expect(actor.getSnapshot().context.lost).toEqual(LOST);
    });

    it('adds what typed HTML loses to what the stored content loses', () => {
        const { run, say } = withEditors();
        const actor = run();
        actor.send({ type: 'content.opened', value: 'a', lost: LOST });
        say({
            type: 'content.changed',
            html: 'b',
            lost: [...LOST, { kind: 'element', name: 'div', count: 1 }],
        });
        expect(actor.getSnapshot().context.lost).toEqual([
            { kind: 'element', name: 'iframe', count: 2 },
            { kind: 'element', name: 'div', count: 1 },
        ]);
        expect(actor.getSnapshot().context.stored).toBe(LOST);
    });

    it('gives the text what it had when the element moved', () => {
        const { run, say, log } = withEditors();
        const first = run();
        first.send({ type: 'content.opened', value: 'a', lost: [] });
        say({ type: 'content.changed', html: 'b' });
        first.send({ type: 'element.leaves' });
        const snapshot = first.getPersistedSnapshot();
        first.stop();
        log();

        const second = run(snapshot);
        expect(log()).toEqual([open('b', SAVED)]);
        // Other content has nothing to do with what was saved
        second.send({ type: 'content.opened', value: 'c', lost: [] });
        expect(log()).toEqual([open('c')]);
        expect(second.getSnapshot().context.saved).toBeUndefined();
    });

    it('applies a dialog, closes it, and gives the focus back unless the form is sent', () => {
        const { run, say, log } = withEditors();
        const actor = run();
        const fields = { address: '/x' };
        for (const back of [true, false]) {
            say({ type: 'dialog.open', dialog: 'link', attributes: { href: '/a' } });
            expect(actor.getSnapshot().context.target.attributes).toEqual({ href: '/a' });
            expect(log()).toEqual([focus('dialog')]);
            actor.send({ type: 'dialog.apply', dialog: 'link', fields, focus: back });
            expect(actor.getSnapshot().value).toMatchObject({ editing: 'writing' });
            expect(log()).toEqual([
                { type: 'apply', dialog: 'link', fields },
                { type: 'drop' },
                ...(back ? [{ type: 'focus' }] : []),
            ]);
        }
    });

    it('starts each dialog afresh', () => {
        const { run } = withEditors();
        const actor = run();
        actor.send({ type: 'dialog.open', dialog: 'link' });
        const { id } = actor.getSnapshot().context.target;
        actor.send({ type: 'dialog.open', dialog: 'link' });
        expect(actor.getSnapshot().context.target.id).not.toBe(id);
    });

    it('goes to the refused field only when the form sent the dialog', () => {
        const { run, log } = withEditors();
        const actor = run();
        actor.send({ type: 'dialog.open', dialog: 'link' });
        log();
        actor.send({ type: 'dialog.refuse', refusal: 'link-address' });
        expect(log()).toEqual([]);
        actor.send({ type: 'dialog.refuse', refusal: 'link-address', focus: true });
        expect(log()).toEqual([focus('refused')]);
    });

    it('passes on what the toolbar does', () => {
        const { run, say, log } = withEditors();
        const actor = run();
        say({ type: 'text.shown', tools: [[tool('bold')], [tool('link'), tool('row-add')]] });
        actor.send({ type: 'tool.used', name: 'bold', position: 1 });
        expect(actor.getSnapshot().context.tool).toBe(1);
        actor.send({ type: 'tool.focused', position: 3 });
        actor.send({ type: 'focus.back' });
        expect(log()).toEqual([{ type: 'use', name: 'bold' }, focus('tool'), { type: 'focus' }]);
        // A button that is gone can't be the one for Tab
        say({ type: 'text.shown', tools: [[tool('bold')]] });
        expect(actor.getSnapshot().context.tool).toBe(1);
    });

    it('shows the HTML, and what was typed there in the text', async () => {
        const { run, say, log } = withEditors();
        const actor = run();
        actor.send({ type: 'content.opened', value: 'a', lost: LOST });
        actor.send({ type: 'tool.used', name: 'bold', position: 2 });
        log();
        actor.send({ type: 'source.show' });
        expect(actor.getSnapshot().context.tool).toBe(0);
        await settled();
        expect(log()).toEqual([
            { type: 'drop' },
            { source: 'starts', module: true },
            { source: { type: 'open', value: 'a' } },
            focus('source'),
        ]);
        actor.send({ type: 'focus.back' });
        expect(log()).toEqual([{ source: { type: 'focus' } }]);

        say({ type: 'content.changed', html: 'b', lost: [] });
        log();
        actor.send({ type: 'source.hide' });
        expect(log()).toEqual([{ type: 'replace', value: 'b' }, focus('editor')]);
        expect(actor.getSnapshot().value).toEqual({ editing: 'writing', notice: 'short' });
    });

    it('shows other content wherever it comes', async () => {
        const { run, log } = withEditors();
        const actor = run();
        const other = { type: 'content.opened', value: 'b', lost: [] } as const;
        actor.send({ type: 'content.opened', value: 'a', lost: [] });
        actor.send({ type: 'dialog.open', dialog: 'link' });
        actor.send(other);
        expect(actor.getSnapshot().value).toMatchObject({ editing: 'writing' });

        actor.send({ type: 'source.show' });
        actor.send({ ...other, value: 'c' });
        expect(actor.getSnapshot().value).toMatchObject({ editing: { source: 'loading' } });
        await settled();
        expect(log()).toContainEqual({ source: { type: 'open', value: 'c' } });

        actor.send({ ...other, value: 'd' });
        expect(actor.getSnapshot().value).toMatchObject({ editing: { source: 'shown' } });
        expect(log()).toEqual([
            open('d'),
            { source: 'starts', module: true },
            { source: { type: 'open', value: 'd' } },
            focus('source'),
        ]);
    });

    it('goes back to the button when the HTML view does not load', async () => {
        const { actor, load } = start();
        const targets: string[] = [];
        actor.on('focus.requested', ({ target }) => targets.push(target));
        actor.send({ type: 'source.show' });
        load.reject(new Error('offline'));
        await settled();
        expect(targets).toEqual(['source-tool']);
    });
});
