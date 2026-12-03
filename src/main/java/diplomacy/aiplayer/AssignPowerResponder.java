package diplomacy.aiplayer;

import diplomacy.common.Messages;
import diplomacy.model.Power;
import diplomacy.ontology.AssignPower;
import diplomacy.ontology.Failed;
import diplomacy.ontology.Ready;
import jade.domain.FIPAAgentManagement.NotUnderstoodException;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.proto.AchieveREResponder;
import java.io.IOException;

/**
 * Answers the Game Master's AssignPower request (MSC 09; UC 02 steps 1 and 2). The agent
 * loads the named personality from the profile file and takes the power, then confirms with
 * Ready(power). If the personality is missing it answers FAILURE Failed(power, reason), and
 * the Game Master aborts setup.
 */
public class AssignPowerResponder extends AchieveREResponder {
    private final MessageTemplate template;
    private final AIPlayerAgent agent;

    public AssignPowerResponder(AIPlayerAgent agent) {
        this(agent, Messages.requestTemplate(Messages.ASSIGN));
    }

    private AssignPowerResponder(AIPlayerAgent agent, MessageTemplate template) {
        super(agent, template);
        this.agent = agent;
        this.template = template;
    }

    public MessageTemplate getTemplate() {
        return template;
    }

    @Override
    protected ACLMessage handleRequest(ACLMessage request) throws NotUnderstoodException {
        AssignPower assign = Messages.content(agent, request, AssignPower.class);
        if (assign == null || assign.getPower() == null) {
            throw new NotUnderstoodException("an AI Player expects an AssignPower request");
        }
        // No AGREE: Ready or Failed follows at once.
        return null;
    }

    @Override
    protected ACLMessage prepareResultNotification(ACLMessage request, ACLMessage response) {
        AssignPower assign = Messages.content(agent, request, AssignPower.class);
        Power power = assign.getPower();
        try {
            PersonalityProfile profile = PersonalityProfile.load(assign.getPersonality());
            agent.joinGame(power, profile, request.getSender());
            return Messages.reply(agent, request, ACLMessage.INFORM, new Ready(power));
        } catch (IOException e) {
            AIPlayerAgent.LOG.warning(agent.getLocalName() + " cannot play " + power + ": " + e.getMessage());
            return Messages.reply(agent, request, ACLMessage.FAILURE, new Failed(power, e.getMessage()));
        }
    }
}
