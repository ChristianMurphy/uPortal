import { fromPromise, type NonReducibleUnknown, type PromiseActorLogic } from 'xstate';

/**
 * An actor for a request that changes something and must not be sent twice.
 *
 * When an element moves in the page, its actor stops and is restored, and a `fromPromise` actor
 * then starts again. This one goes on with the request that is already on its way, and its outcome
 * reaches the restored machine. It has no abort signal, because a request that was sent can't be
 * taken back.
 *
 * It recognizes the request by its input, so the `input` of the `invoke` must be a function that
 * returns a new object each time.
 */
export function fromWrite<TOutput, TInput extends NonReducibleUnknown & object>(
    write: (input: TInput) => Promise<TOutput>,
): PromiseActorLogic<TOutput, TInput> {
    const sent = new WeakMap<TInput, Promise<TOutput>>();
    return fromPromise<TOutput, TInput>(({ input }) => {
        const before = sent.get(input);
        if (before !== undefined) {
            return before;
        }
        const request = write(input);
        sent.set(input, request);
        return request;
    });
}
