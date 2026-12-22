// what the canvas draws: the saved graph, plus a node per source and the quality behind it on a split stream or download

package com.riki.chordwave.ui.screens.settings.appmanager

import com.riki.chordwave.modules.graph.AudioStage
import com.riki.chordwave.modules.graph.AppGraph
import com.riki.chordwave.modules.graph.GraphNode
import com.riki.chordwave.modules.graph.GraphWire
import com.riki.chordwave.modules.graph.NodeKind
import com.riki.chordwave.modules.graph.Slot
import com.riki.chordwave.modules.graph.SlotView
import com.riki.chordwave.modules.graph.SplitNodes

internal object GraphScene {

    // a source's cable is there unless it's paused in the slot, its quality's cable unless that quality node is unplugged
    fun expand(graph: AppGraph, slots: Map<Slot, SlotView>): AppGraph {
        val nodes = graph.nodes.toMutableList()
        val wires = graph.wires.toMutableList()
        for (slot in Slot.entries) {
            if (!graph.isSplit(slot)) continue
            val view = slots[slot] ?: continue
            for (row in view.rows) {
                val source = SplitNodes.sourceId(slot, row.id)
                nodes += GraphNode(source, NodeKind.Source)
                if (!row.paused) wires += GraphWire(slot.nodeId, row.id, source)
                if (slot == Slot.Stream) {
                    val audio = SplitNodes.audioId(row.id)
                    nodes += GraphNode(audio, NodeKind.AudioLab)
                    if (AudioStage.Chain.wire !in graph.bypassedFx[row.id].orEmpty()) {
                        wires += GraphWire(source, SplitNodes.AudioSocket, audio)
                    }
                }
                val quality = view.qualities[row.id] ?: continue
                val qualityNode = SplitNodes.qualityId(slot, row.id)
                nodes += GraphNode(qualityNode, NodeKind.Quality)
                if (quality.plugged) wires += GraphWire(source, SplitNodes.QualitySocket, qualityNode)
            }
        }
        return graph.copy(nodes = nodes, wires = wires)
    }
}
