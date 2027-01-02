import { fromPromise, type NonReducibleUnknown, type PromiseActorLogic } from 'xstate';

/**
 * An actor for a request that changes something and must not be sent twice.
 *
 * When an element moves in the page, its actor stops and is restored, and a `fromPromise` actor
 * then starts again. This one goes on with the request that is already on its way, and its outcome
 * reaches the restored machine. It has no abort signal, because a request that was sent can't be
 * taken back.
 *
 * Each time the machine invokes it, it sends a request. Only an actor that is restored goes on with
 * an earlier one. It finds that by its input, so the `input` of the `invoke` must be a function that
 * returns an object.
 */
export function fromWrite<TOutput, TInput extends NonReducibleUnknown & object>(
    write: (input: TInput) => Promise<TOutput>,
): PromiseActorLogic<TOutput, TInput> {
    const sent = new WeakMap<TInput, Promise<TOutput>>();
    const logic = fromPromise<TOutput, TInput>(({ input }) => {
        const request = sent.get(input) ?? write(input);
        sent.set(input, request);
        return request;
    });
    return {
        ...logic,
        // XState calls this for a new actor, and not for a restored one
        getInitialSnapshot: (scope, input) => {
            sent.delete(input);
            return logic.getInitialSnapshot(scope, input);
        },
    };
}
