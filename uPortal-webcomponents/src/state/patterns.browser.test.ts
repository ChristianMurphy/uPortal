/**
 * The pattern for state and effects of a component (docs/developer/web-components, "State
 * machines"), case by case. Each test is an example that other components can follow.
 */
import { html, LitElement, type PropertyValues, type TemplateResult } from 'lit';
import { afterEach, describe, expect, it, vi } from 'vite-plus/test';
import { assign, emit, fromCallback, fromPromise, setup, type AnyStateMachine } from 'xstate';
import { deferred } from '../test-support/deferred';
import { ActorController } from './actor-controller';
import { fromWrite } from './from-write';
import { supply } from './supply';

let tags = 0;
const places: HTMLElement[] = [];

/** Defines the class, and puts an element of it in the page. */
async function show<T extends LitElement>(type: new () => T): Promise<T> {
    tags += 1;
    customElements.define(`test-pattern-${tags}`, type);
    const place = document.createElement('div');
    places.push(place);
    document.body.append(place);
    const element = new type();
    place.append(element);
    await element.updateComplete;
    return element;
}

/** Moves the element in the page, as the portal does when the user moves a portlet. */
async function move(element: LitElement): Promise<void> {
    const place = document.createElement('section');
    places.push(place);
    document.body.append(place);
    place.append(element);
    await element.updateComplete;
}

/** An element without content that runs the machine. */
function running<TMachine extends AnyStateMachine>(machine: TMachine) {
    return show(
        class extends LitElement {
            readonly machine: ActorController<TMachine> = new ActorController(this, machine);
        },
    );
}

afterEach(() => {
    for (const place of places.splice(0)) {
        place.remove();
    }
});

const inShadow = (element: LitElement, selector: string) =>
    element.shadowRoot?.querySelector<HTMLElement>(selector) ?? null;

const popupMachine = setup({
    types: {},
    actions: { focusButton: () => {} },
}).createMachine({
    initial: 'closed',
    states: {
        closed: {
            on: { open: { target: 'open', actions: emit({ type: 'focus.requested' as const }) } },
        },
        open: { on: { close: { target: 'closed', actions: 'focusButton' } } },
    },
});

const questionsMachine = setup({
    types: {},
    actions: { sendAnswer: (_args, _params: { question: string }) => {} },
}).createMachine({
    context: { open: ['first', 'second'] },
    on: {
        answer: {
            actions: [
                {
                    type: 'sendAnswer',
                    params: ({ context }) => ({ question: context.open[0] ?? '' }),
                },
                assign({ open: ({ context }) => context.open.slice(1) }),
            ],
        },
    },
});

describe('work with the nodes of a render', () => {
    it('needs the new nodes: an emitted event and its effect', async () => {
        const element = await show(
            class extends LitElement {
                readonly popup = new ActorController(this, popupMachine, {
                    effects: {
                        'focus.requested': () => {
                            inShadow(this, '.item')?.focus();
                        },
                    },
                });
                override render(): TemplateResult {
                    return html`<button></button>${
                            this.popup.snapshot.matches('open')
                                ? html`<a class="item" href="#x">x</a>`
                                : ''
                        }`;
                }
            },
        );
        element.popup.send({ type: 'open' });
        await element.updateComplete;
        expect(element.shadowRoot?.activeElement?.className).toBe('item');
    });

    it('needs the old nodes: an action that the element supplies, which runs at once', async () => {
        const seen: (Element | null | undefined)[] = [];
        const element = await show(
            class extends LitElement {
                readonly popup: ActorController<typeof popupMachine> = new ActorController(
                    this,
                    supply(popupMachine, {
                        // Before the render that removes the item with the focus, because the
                        // browser drops the focus together with the item
                        focusButton: () => {
                            seen.push(inShadow(this, '.item'));
                            inShadow(this, 'button')?.focus();
                        },
                    }),
                );
                override render(): TemplateResult {
                    return html`<button></button>${
                            this.popup.snapshot.matches('open')
                                ? html`<a class="item" href="#x">x</a>`
                                : ''
                        }`;
                }
            },
        );
        element.popup.send({ type: 'open' });
        await element.updateComplete;
        element.popup.send({ type: 'close' });
        expect(seen[0]).not.toBeNull();
        expect(element.shadowRoot?.activeElement?.localName).toBe('button');
    });

    it('holds while a state lasts: updated() compares the page with the state', async () => {
        const element = await show(
            class extends LitElement {
                readonly popup = new ActorController(this, popupMachine);
                shown = 0;
                override render(): TemplateResult {
                    return this.popup.snapshot.matches('open')
                        ? html`<dialog
                              @close=${() => {
                                  this.requestUpdate();
                              }}
                          ></dialog>`
                        : html``;
                }
                protected override updated(changed: PropertyValues<this>): void {
                    super.updated(changed);
                    const dialog = this.renderRoot.querySelector('dialog');
                    if (dialog !== null && !dialog.matches(':modal')) {
                        dialog.close();
                        dialog.showModal();
                        this.shown += 1;
                    }
                }
            },
        );
        const modal = () => inShadow(element, 'dialog')?.matches(':modal');
        element.popup.send({ type: 'open' });
        await element.updateComplete;
        expect(modal()).toBe(true);

        element.requestUpdate();
        await element.updateComplete;
        expect(element.shown).toBe(1);

        // The browser closes it with the move, and the state is the same
        await move(element);
        expect(modal()).toBe(true);
        expect(element.shown).toBe(2);

        (inShadow(element, 'dialog') as HTMLDialogElement).close();
        await vi.waitFor(() => {
            expect(modal()).toBe(true);
        });
    });

    it('holds after renders for another machine of the same element too', async () => {
        const counter = setup({
            types: {},
        }).createMachine({
            context: { count: 0 },
            on: { increment: { actions: assign({ count: ({ context }) => context.count + 1 }) } },
        });
        const element = await show(
            class extends LitElement {
                readonly popup = new ActorController(this, popupMachine);
                readonly counter = new ActorController(this, counter);
                readonly placed: string[] = [];
                override render(): TemplateResult {
                    return html`<p>${this.counter.snapshot.context.count}</p>`;
                }
                protected override updated(changed: PropertyValues<this>): void {
                    super.updated(changed);
                    if (this.popup.snapshot.matches('open')) {
                        this.placed.push(inShadow(this, 'p')?.textContent ?? '');
                    }
                }
            },
        );
        element.popup.send({ type: 'open' });
        await element.updateComplete;
        element.counter.send({ type: 'increment' });
        await element.updateComplete;
        expect(element.placed).toEqual(['0', '1']);
    });
});

/** A machine that sends one request, and how often it was sent. */
const request = (actor: 'fromPromise' | 'fromWrite') => {
    const answer = deferred<string>();
    const calls = vi.fn(() => answer.promise);
    const send = actor === 'fromPromise' ? fromPromise(calls) : fromWrite(calls);
    const machine = setup({
        types: {},
        actors: { send },
    }).createMachine({
        context: { answers: [] },
        initial: 'sending',
        states: {
            sending: {
                invoke: {
                    src: 'send',
                    input: () => ({}),
                    onDone: {
                        target: 'sent',
                        actions: assign({
                            answers: ({ context, event }) => [...context.answers, event.output],
                        }),
                    },
                },
            },
            sent: {},
        },
    });
    return { answer, calls, machine };
};

describe('a dialog that an effect has to work with', () => {
    it('is still closed in an effect when updated() opens it, so the effect opens it', async () => {
        const open: string[] = [];
        const note = (element: LitElement, when: string) => {
            const dialog = element.shadowRoot?.querySelector('dialog') ?? null;
            open.push(`${when}: ${dialog?.open}`);
            return dialog;
        };
        const element = await show(
            class extends LitElement {
                readonly popup = new ActorController(this, popupMachine, {
                    effects: {
                        'focus.requested': () => {
                            note(this, 'effect');
                        },
                    },
                });
                override render(): TemplateResult {
                    return this.popup.snapshot.matches('open') ? html`<dialog></dialog>` : html``;
                }
                protected override updated(changed: PropertyValues<this>): void {
                    super.updated(changed);
                    const dialog = this.renderRoot.querySelector('dialog');
                    dialog?.showModal();
                    if (dialog !== null) {
                        note(this, 'updated');
                    }
                }
            },
        );
        element.popup.send({ type: 'open' });
        await element.updateComplete;
        expect(open).toEqual(['effect: false', 'updated: true']);
    });
});

describe('something outside the element that holds while a state lasts', () => {
    it('is an actor that undoes it, also when the element is removed', async () => {
        const { body } = document;
        const element = await running(
            setup({
                types: {},
                actors: {
                    keepPageStill: fromCallback(() => {
                        const before = body.style.overflow;
                        body.style.overflow = 'hidden';
                        return () => {
                            body.style.overflow = before;
                        };
                    }),
                },
            }).createMachine({
                initial: 'closed',
                states: {
                    closed: { on: { open: 'open' } },
                    open: { invoke: { src: 'keepPageStill' }, on: { close: 'closed' } },
                },
            }),
        );
        element.machine.send({ type: 'open' });
        expect(body.style.overflow).toBe('hidden');
        element.machine.send({ type: 'close' });
        expect(body.style.overflow).toBe('');
        element.machine.send({ type: 'open' });
        element.remove();
        expect(body.style.overflow).toBe('');
    });
});

describe('a supplied action that makes the element leave the page', () => {
    it('leaves a popup closed when the focus on its button does it', async () => {
        const element = await show(
            class extends LitElement {
                readonly popup: ActorController<typeof popupMachine> = new ActorController(
                    this,
                    supply(popupMachine, {
                        focusButton: () => {
                            inShadow(this, 'button')?.focus();
                        },
                    }),
                );
                override render(): TemplateResult {
                    return html`<button></button>${
                            this.popup.snapshot.matches('open') ? html`<p class="panel"></p>` : ''
                        }`;
                }
            },
        );
        element.popup.send({ type: 'open' });
        await element.updateComplete;
        element.addEventListener('focusin', () => {
            element.remove();
        });
        element.popup.send({ type: 'close' });
        expect(element.isConnected).toBe(false);

        await move(element);
        expect(element.popup.snapshot.value).toBe('closed');
        expect(inShadow(element, '.panel')).toBeNull();
    });

    it('does not ask again what was answered', async () => {
        const answers: string[] = [];
        const element = await show(
            class extends LitElement {
                readonly questions: ActorController<typeof questionsMachine> = new ActorController(
                    this,
                    supply(questionsMachine, {
                        sendAnswer: (_, { question }) => {
                            answers.push(question);
                            this.remove();
                        },
                    }),
                );
                override render(): TemplateResult {
                    return html`<p>${this.questions.snapshot.context.open[0]}</p>`;
                }
            },
        );
        element.questions.send({ type: 'answer' });
        await move(element);
        expect(inShadow(element, 'p')?.textContent).toBe('second');
        element.questions.send({ type: 'answer' });
        await move(element);
        expect(answers).toEqual(['first', 'second']);
    });
});

describe('work that goes on while the element moves', () => {
    it('sends a fromPromise request again, so that one has to be safe to repeat', async () => {
        const { calls, machine } = request('fromPromise');
        const element = await running(machine);
        await move(element);
        expect(calls).toHaveBeenCalledTimes(2);
    });

    it('sends a fromWrite request once, and its answer still arrives', async () => {
        const { answer, calls, machine } = request('fromWrite');
        const element = await running(machine);
        await move(element);
        await move(element);
        expect(calls).toHaveBeenCalledTimes(1);

        answer.resolve('saved');
        await vi.waitFor(() => {
            expect(element.machine.snapshot.value).toBe('sent');
        });
        expect(element.machine.snapshot.context.answers).toEqual(['saved']);
    });

    it('takes the answer that arrived while the element was out of the page', async () => {
        const { answer, calls, machine } = request('fromWrite');
        const element = await running(machine);
        element.remove();
        answer.resolve('saved');
        await answer.promise;
        await move(element);
        await vi.waitFor(() => {
            expect(element.machine.snapshot.value).toBe('sent');
        });
        expect(calls).toHaveBeenCalledTimes(1);
    });

    it('sends the next fromWrite request of the same machine', async () => {
        const calls = vi.fn(() => Promise.resolve());
        const element = await running(
            setup({
                types: {},
                actors: { save: fromWrite(calls) },
            }).createMachine({
                initial: 'idle',
                states: {
                    idle: { on: { save: 'saving' } },
                    saving: { invoke: { src: 'save', input: () => ({}), onDone: 'idle' } },
                },
            }),
        );
        for (const times of [1, 2]) {
            element.machine.send({ type: 'save' });
            expect(calls).toHaveBeenCalledTimes(times);
            // One save after the other
            // oxlint-disable-next-line no-await-in-loop
            await vi.waitFor(() => {
                expect(element.machine.snapshot.value).toBe('idle');
            });
        }
    });

    it('sends a fromWrite request again when it is asked for with the same input', async () => {
        const calls = vi.fn<() => Promise<string>>().mockRejectedValueOnce(new Error('offline'));
        calls.mockResolvedValue('saved');
        const element = await running(
            setup({
                types: {},
                actors: { save: fromWrite(calls) },
            }).createMachine({
                context: { request: {} },
                initial: 'saving',
                states: {
                    saving: {
                        invoke: {
                            src: 'save',
                            input: ({ context }) => context.request,
                            onDone: 'saved',
                            onError: 'failed',
                        },
                    },
                    failed: { on: { retry: 'saving' } },
                    saved: { on: { retry: 'saving' } },
                },
            }),
        );
        await vi.waitFor(() => {
            expect(element.machine.snapshot.value).toBe('failed');
        });
        for (const times of [2, 3]) {
            element.machine.send({ type: 'retry' });
            expect(calls).toHaveBeenCalledTimes(times);
            // oxlint-disable-next-line no-await-in-loop -- One after the other
            await vi.waitFor(() => {
                expect(element.machine.snapshot.value).toBe('saved');
            });
        }
    });

    it('sends a fromWrite request again after it was canceled', async () => {
        const first = deferred<string>();
        const calls = vi.fn<() => Promise<string>>(() => new Promise(() => undefined));
        calls.mockReturnValueOnce(first.promise);
        const element = await running(
            setup({
                types: {},
                actors: { save: fromWrite(calls) },
            }).createMachine({
                context: { request: {} },
                initial: 'saving',
                states: {
                    saving: {
                        invoke: {
                            src: 'save',
                            input: ({ context }) => context.request,
                            onDone: 'saved',
                        },
                        on: { cancel: 'idle' },
                    },
                    idle: { on: { go: 'saving' } },
                    saved: {},
                },
            }),
        );
        element.machine.send({ type: 'cancel' });
        first.resolve('the answer to the canceled request');
        await first.promise;
        element.machine.send({ type: 'go' });
        await new Promise((resolve) => setTimeout(resolve, 10));
        expect(calls).toHaveBeenCalledTimes(2);
        expect(element.machine.snapshot.value).toBe('saving');
    });

    it('gets the error of a fromWrite request that failed while the element was away', async () => {
        const { answer, calls, machine } = request('fromWrite');
        const element = await running(machine);
        element.remove();
        answer.reject(new Error('offline'));
        await answer.promise.catch(() => undefined);
        vi.spyOn(console, 'error').mockImplementation(() => {});
        await move(element);
        await vi.waitFor(() => {
            expect(element.machine.snapshot.status).toBe('error');
        });
        expect(calls).toHaveBeenCalledTimes(1);
        vi.restoreAllMocks();
    });

    it('loses a delayed transition, and keeps a fromCallback timer', async () => {
        const wait = 10;
        const delayed = await running(
            setup({}).createMachine({
                initial: 'waiting',
                states: { waiting: { after: { [wait]: 'over' } }, over: {} },
            }),
        );
        const timed = await running(
            setup({
                types: {},
                actors: {
                    timer: fromCallback(({ sendBack }) => {
                        const timer = setTimeout(() => {
                            sendBack({ type: 'time.over' });
                        }, wait);
                        return () => {
                            clearTimeout(timer);
                        };
                    }),
                },
            }).createMachine({
                initial: 'waiting',
                states: {
                    waiting: { invoke: { src: 'timer' }, on: { 'time.over': 'over' } },
                    over: {},
                },
            }),
        );
        await Promise.all([move(delayed), move(timed)]);
        await vi.waitFor(() => {
            expect(timed.machine.snapshot.value).toBe('over');
        });
        await new Promise((resolve) => setTimeout(resolve, wait * 3));
        expect(delayed.machine.snapshot.value).toBe('waiting');
    });
});

describe('an object that can refer to itself', () => {
    it('stays out of the saved context behind a function', async () => {
        const store: { self?: unknown; name: string } = { name: 'kept' };
        store.self = store;
        const element = await running(
            setup({
                types: {},
            }).createMachine({ context: { store: () => store, count: 1 } }),
        );
        await move(element);
        expect(element.machine.snapshot.context.store().name).toBe('kept');
        expect(element.machine.snapshot.context.count).toBe(1);
    });
});

describe('an event for every render', () => {
    it('does not render forever when a guard lets through only a change', async () => {
        const machine = setup({
            types: {},
            guards: { isOther: ({ context, event }) => context.width !== event.width },
        }).createMachine({
            context: { width: 0 },
            on: {
                rendered: {
                    guard: 'isOther',
                    actions: assign({ width: ({ event }) => event.width }),
                },
            },
        });
        const element = await show(
            class extends LitElement {
                readonly machine = new ActorController(this, machine);
                renders = 0;
                protected override updated(changed: PropertyValues<this>): void {
                    super.updated(changed);
                    this.renders += 1;
                    this.machine.send({ type: 'rendered', width: 5 });
                }
            },
        );
        await new Promise((resolve) => setTimeout(resolve, 30));
        // One for the start, and one for the width that was new
        expect(element.renders).toBe(2);
    });
});

const logged = () => vi.spyOn(console, 'error').mockImplementation(() => {});

describe('an error', () => {
    const failure = new Error('on purpose');
    afterEach(() => {
        vi.restoreAllMocks();
    });

    it('in an effect is logged, and the next effect and the machine go on', async () => {
        const log = logged();
        const after = vi.fn();
        const machine = setup({
            types: {},
        }).createMachine({
            on: { go: { actions: [emit({ type: 'first' }), emit({ type: 'second' })] } },
        });
        const element = await show(
            class extends LitElement {
                readonly machine = new ActorController(this, machine, {
                    effects: {
                        first: () => {
                            throw failure;
                        },
                        second: after,
                    },
                });
            },
        );
        element.machine.send({ type: 'go' });
        await element.updateComplete;
        element.machine.send({ type: 'go' });
        await element.updateComplete;
        expect(after).toHaveBeenCalledTimes(2);
        expect(log).toHaveBeenCalledWith(`An effect of <${element.localName}> failed.`, failure);
    });

    it('in a supplied action is logged, and the machine goes on', async () => {
        const log = logged();
        const element = await running(
            supply(popupMachine, {
                focusButton: () => {
                    throw failure;
                },
            }),
        );
        element.machine.send({ type: 'open' });
        element.machine.send({ type: 'close' });
        expect(element.machine.snapshot.value).toBe('closed');
        element.machine.send({ type: 'open' });
        expect(element.machine.snapshot.value).toBe('open');
        expect(log).toHaveBeenCalledWith('The action focusButton failed.', failure);
    });

    it('in an async function is logged too', async () => {
        const log = logged();
        const element = await running(
            supply(popupMachine, { focusButton: () => Promise.reject(failure) }),
        );
        element.machine.send({ type: 'open' });
        element.machine.send({ type: 'close' });
        await vi.waitFor(() => {
            expect(log).toHaveBeenCalledWith('The action focusButton failed.', failure);
        });
    });

    it('in the machine itself stops it, and is logged', async () => {
        const log = logged();
        const element = await running(
            setup({
                types: {},
                actions: {
                    fail: () => {
                        throw failure;
                    },
                },
            }).createMachine({ on: { go: { actions: 'fail' } } }),
        );
        element.machine.send({ type: 'go' });
        expect(element.machine.snapshot.status).toBe('error');
        expect(log).toHaveBeenCalledWith(`The machine of <${element.localName}> stopped.`, failure);
        // Once, and not again with every move
        await move(element);
        await move(element);
        expect(log).toHaveBeenCalledTimes(1);
        expect(element.machine.snapshot.status).toBe('error');
    });
});

describe('supply', () => {
    const machine = setup({
        types: {},
        actions: { add: (_args, _params: { by: number }) => {} },
    }).createMachine({
        context: { count: 3 },
        on: { go: { actions: { type: 'add', params: ({ event }) => ({ by: event.by }) } } },
    });

    it('gives the function what the machine gives it', async () => {
        const add = vi.fn();
        const element = await running(
            supply(machine, {
                add: ({ context }, { by }) => {
                    add(context.count, by);
                },
            }),
        );
        element.machine.send({ type: 'go', by: 4 });
        expect(add.mock.calls).toEqual([[3, 4]]);
    });

    it('refuses an action of XState, which would do nothing', () => {
        expect(() => supply(machine, { add: assign({ count: 1 }) })).toThrow(
            'The action add is not a plain function',
        );
    });
});
