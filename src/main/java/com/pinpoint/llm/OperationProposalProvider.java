package com.pinpoint.llm;

public interface OperationProposalProvider {
    Draft propose(OperationProposalRequest request);
    record Draft(OperationProposalRequest.Operation operation, OperationArguments arguments) { }
}
