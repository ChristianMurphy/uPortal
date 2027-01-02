/**
 * The localized messages of a component, as an XState machine (MOD-D31).
 *
 * ```
 * idle      no locale yet, or a component without messages
 * loading   GET the messages of the locale; the ones before stay meanwhile
 * ready     loaded, or not: then the component shows its English defaults
 * ```
 */
import { assign, fromPromise, setup } from 'xstate';
import type { ApiClient } from './api-client';
import { loadMessages, messageKeys, type Messages } from './i18n';

export interface MessagesInput {
    readonly api: ApiClient;
    readonly locale: string;
    readonly keys: readonly string[];
}

interface MessagesContext {
    readonly request: MessagesInput | undefined;
    readonly messages: Messages;
}

/** The locale to show, each time the element renders. */
interface MessagesEvent {
    readonly type: 'locale.used';
    readonly api: ApiClient;
    readonly locale: string;
    /** The keys of the component's own English messages. */
    readonly keys: readonly string[];
}

/** The request to send; entering "loading" set it. */
function requestOf({ request }: MessagesContext): MessagesInput {
    /* v8 ignore if -- unreachable: the one transition into "loading" sets it */
    if (request === undefined) {
        throw new Error('No locale to load messages for');
    }
    return request;
}

export const messagesMachine = setup({
    // oxlint-disable-next-line typescript/no-unnecessary-type-assertion, typescript/no-unsafe-type-assertion -- XState reads the machine's types from it
    types: {} as {
        context: MessagesContext;
        events: MessagesEvent;
    },
    actors: {
        // Never rejects, see loadMessages
        load: fromPromise<Messages, MessagesInput>(({ input }) =>
            loadMessages(input.api, input.locale, input.keys),
        ),
    },
    guards: {
        needsMessages: ({ context, event }) =>
            event.keys.length > 0 && event.locale !== context.request?.locale,
    },
}).createMachine({
    id: 'messages',
    context: { request: undefined, messages: {} },
    initial: 'idle',
    on: {
        'locale.used': {
            guard: 'needsMessages',
            target: '.loading',
            actions: assign({
                request: ({ event: { api, locale, keys } }) => ({
                    api,
                    locale,
                    keys: messageKeys(keys),
                }),
            }),
        },
    },
    states: {
        idle: {},
        loading: {
            invoke: {
                id: 'load',
                src: 'load',
                input: ({ context }) => requestOf(context),
                onDone: {
                    target: 'ready',
                    actions: assign({ messages: ({ event }) => event.output }),
                },
            },
        },
        ready: {},
    },
});
