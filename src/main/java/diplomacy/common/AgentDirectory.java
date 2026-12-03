package diplomacy.common;

import diplomacy.model.Power;
import jade.core.AID;
import jade.core.Agent;
import jade.domain.DFService;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.Property;
import jade.domain.FIPAAgentManagement.SearchConstraints;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import jade.domain.FIPAException;
import jade.util.leap.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Registers an agent with JADE's Directory Facilitator and looks agents up (Development
 * Steps, item 2). Every agent is registered under game-master, logger or nation-power. A
 * nation power adds the power it plays to its entry once it has one, which is how the other
 * powers and the Logger find out which agent to address for which power.
 */
public final class AgentDirectory {
    public static final String GAME_MASTER = "game-master";
    public static final String LOGGER = "logger";
    public static final String NATION_POWER = "nation-power";

    private static final String POWER_NAME = "power-name";
    private static final String POWER_COLOUR = "power-colour";
    private static final String POWER_HUMAN = "power-human";
    private static final Logger LOG = Logger.getLogger(AgentDirectory.class.getName());
    /** The agents that have an entry, by full name: the first call registers, later calls modify. */
    private static final Set<String> REGISTERED = ConcurrentHashMap.newKeySet();

    private AgentDirectory() { }

    /** Registers the agent under a service type, replacing any entry it already has. */
    public static void register(Agent a, String service) {
        register(a, service, null);
    }

    /**
     * Registers a nation power together with the power it plays. Passing null for the power
     * leaves the agent registered but takes it out of findPowers(), which is what an AI Player
     * does when a game ends.
     */
    public static void register(Agent a, String service, Power power) {
        DFAgentDescription description = new DFAgentDescription();
        description.setName(a.getAID());
        ServiceDescription sd = new ServiceDescription();
        sd.setType(service);
        sd.setName(a.getLocalName());
        if (power != null) {
            sd.addProperties(new Property(POWER_NAME, power.getName()));
            sd.addProperties(new Property(POWER_COLOUR, power.getColour()));
            sd.addProperties(new Property(POWER_HUMAN, String.valueOf(power.getIsHuman())));
        }
        description.addServices(sd);
        try {
            if (REGISTERED.contains(a.getName())) {
                DFService.modify(a, description);
            } else {
                DFService.register(a, description);
                REGISTERED.add(a.getName());
            }
        } catch (FIPAException e) {
            LOG.log(Level.WARNING, a.getLocalName() + " could not register as " + service, e);
        }
    }

    /** Removes the agent from the Directory Facilitator. */
    public static void deregister(Agent a) {
        if (REGISTERED.remove(a.getName())) {
            try {
                DFService.deregister(a);
            } catch (FIPAException e) {
                LOG.log(Level.FINE, a.getLocalName() + " was not registered", e);
            }
        }
    }

    /** The agent offering a service, or null if none is registered. The search is made on behalf of a. */
    public static AID find(Agent a, String service) {
        DFAgentDescription[] found = search(a, service);
        return found.length == 0 ? null : found[0].getName();
    }

    /** Every nation power that currently plays a power, keyed by that power. */
    public static Map<Power, AID> findPowers(Agent a) {
        Map<Power, AID> powers = new LinkedHashMap<>();
        for (DFAgentDescription description : search(a, NATION_POWER)) {
            for (Iterator services = description.getAllServices(); services.hasNext();) {
                Power power = powerIn((ServiceDescription) services.next());
                if (power != null) {
                    powers.put(power, description.getName());
                }
            }
        }
        return powers;
    }

    private static DFAgentDescription[] search(Agent a, String service) {
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType(service);
        template.addServices(sd);
        SearchConstraints all = new SearchConstraints();
        all.setMaxResults(-1L);
        try {
            return DFService.search(a, template, all);
        } catch (FIPAException e) {
            LOG.log(Level.WARNING, a.getLocalName() + " could not search for " + service, e);
            return new DFAgentDescription[0];
        }
    }

    private static Power powerIn(ServiceDescription sd) {
        String name = null;
        String colour = null;
        boolean human = false;
        for (Iterator properties = sd.getAllProperties(); properties.hasNext();) {
            Property p = (Property) properties.next();
            String value = String.valueOf(p.getValue());
            if (POWER_NAME.equals(p.getName())) {
                name = value;
            } else if (POWER_COLOUR.equals(p.getName())) {
                colour = value;
            } else if (POWER_HUMAN.equals(p.getName())) {
                human = Boolean.parseBoolean(value);
            }
        }
        return name == null ? null : new Power(name, colour, human);
    }
}
